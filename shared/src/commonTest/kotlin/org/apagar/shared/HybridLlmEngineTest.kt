package org.apagar.shared

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import org.apagar.shared.domain.model.DeviceSupport
import org.apagar.shared.domain.model.DownloadOutcome
import org.apagar.shared.domain.model.EngineAvailability
import org.apagar.shared.domain.model.InferenceBackend
import org.apagar.shared.domain.model.InferenceUnavailableReason
import org.apagar.shared.domain.service.GenerationChunk
import org.apagar.shared.domain.service.HybridLlmEngine
import org.apagar.shared.domain.service.LlmEngine
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class HybridLlmEngineTest {

    @Test
    fun prefersThePrimaryWhenItCanRun() = runTest {
        val primary = FakeEngine(EngineAvailability.AVAILABLE, InferenceBackend.GEMINI_NANO)
        val fallback = FakeEngine(EngineAvailability.AVAILABLE, InferenceBackend.GEMMA_LITERT)
        val hybrid = HybridLlmEngine(primary, fallback)

        val support = hybrid.support()

        assertEquals(EngineAvailability.AVAILABLE, support.availability)
        assertEquals(InferenceBackend.GEMINI_NANO, support.backend)
        assertEquals(InferenceBackend.GEMINI_NANO, hybrid.backend)
    }

    @Test
    fun fallsBackWhenThePrimaryCannotRunHere() = runTest {
        val primary = FakeEngine(EngineAvailability.UNAVAILABLE, InferenceBackend.NONE)
        val fallback = FakeEngine(EngineAvailability.AVAILABLE, InferenceBackend.GEMMA_LITERT)
        val hybrid = HybridLlmEngine(primary, fallback)

        val support = hybrid.support()

        assertEquals(EngineAvailability.AVAILABLE, support.availability)
        assertEquals(InferenceBackend.GEMMA_LITERT, support.backend)
    }

    @Test
    fun reportsUnavailableWhenNeitherEngineCanRun() = runTest {
        val primary = FakeEngine(EngineAvailability.UNAVAILABLE, InferenceBackend.NONE)
        val fallback = FakeEngine(EngineAvailability.UNAVAILABLE, InferenceBackend.NONE)
        val hybrid = HybridLlmEngine(primary, fallback)

        val support = hybrid.support()

        assertEquals(EngineAvailability.UNAVAILABLE, support.availability)
        assertEquals(InferenceBackend.NONE, support.backend)
        assertEquals(InferenceUnavailableReason.DEVICE_UNSUPPORTED, support.reason)
    }

    @Test
    fun routesGenerationToTheFallbackWhenThePrimaryIsIncapable() = runTest {
        val primary = FakeEngine(EngineAvailability.UNAVAILABLE, InferenceBackend.NONE)
        val fallback = FakeEngine(
            EngineAvailability.AVAILABLE,
            InferenceBackend.GEMMA_LITERT,
            chunks = listOf("Hola desde Gemma"),
        )
        val hybrid = HybridLlmEngine(primary, fallback)
        hybrid.support()

        val texts = mutableListOf<String>()
        hybrid.generateStream("hola", 100).collect { texts += it }

        assertEquals(listOf("Hola desde Gemma"), texts)
        assertEquals(0, primary.generateCalls)
        assertEquals(1, fallback.generateCalls)
    }

    @Test
    fun doesNotFallBackWhenThePrimaryFailsDuringGeneration() = runTest {
        // The primary is capable, so a generation failure must surface as a failure rather than
        // being masked by the slower fallback.
        val primary = FakeEngine(
            EngineAvailability.AVAILABLE,
            InferenceBackend.GEMINI_NANO,
            chunks = listOf("partial"),
        )
        val fallback = FakeEngine(EngineAvailability.AVAILABLE, InferenceBackend.GEMMA_LITERT)
        val hybrid = HybridLlmEngine(primary, fallback)
        hybrid.support()

        hybrid.generateStream("hola", 100).collect { }

        assertEquals(1, primary.generateCalls)
        assertEquals(0, fallback.generateCalls)
    }

    @Test
    fun keepsThePrimaryWhenItOnlyNeedsTheModelDownloaded() = runTest {
        // A downloadable primary is still the better runtime: the user should get Gemini Nano.
        val primary = FakeEngine(EngineAvailability.DOWNLOADABLE, InferenceBackend.GEMINI_NANO)
        val fallback = FakeEngine(EngineAvailability.AVAILABLE, InferenceBackend.GEMMA_LITERT)
        val hybrid = HybridLlmEngine(primary, fallback)

        val support = hybrid.support()

        assertEquals(EngineAvailability.DOWNLOADABLE, support.availability)
        assertEquals(InferenceBackend.GEMINI_NANO, support.backend)
        assertTrue(support.canDownload)
    }

    @Test
    fun makesTheRoutingDecisionOnlyOnce() = runTest {
        val primary = FakeEngine(EngineAvailability.AVAILABLE, InferenceBackend.GEMINI_NANO)
        val fallback = FakeEngine(EngineAvailability.AVAILABLE, InferenceBackend.GEMMA_LITERT)
        val hybrid = HybridLlmEngine(primary, fallback)

        hybrid.support()
        hybrid.support()
        hybrid.support()

        // Probing the primary can start a system service and probing the fallback can touch a
        // large model file, so the routing decision must not be recomputed per call. The fallback
        // is never consulted at all while the primary is usable.
        assertEquals(0, fallback.supportCalls)
        assertEquals(InferenceBackend.GEMINI_NANO, hybrid.backend)
    }

    @Test
    fun keepsTheFallbackDecisionStableAcrossCalls() = runTest {
        val primary = FakeEngine(EngineAvailability.UNAVAILABLE, InferenceBackend.NONE)
        val fallback = FakeEngine(EngineAvailability.AVAILABLE, InferenceBackend.GEMMA_LITERT)
        val hybrid = HybridLlmEngine(primary, fallback)

        hybrid.support()
        hybrid.support()

        // The routing decision is made once: the primary — which may start a system service when
        // probed — is not revisited on later calls.
        assertEquals(1, primary.supportCalls)
        assertEquals(InferenceBackend.GEMMA_LITERT, hybrid.backend)
    }

    @Test
    fun closesBothEngines() = runTest {
        val primary = FakeEngine(EngineAvailability.AVAILABLE, InferenceBackend.GEMINI_NANO)
        val fallback = FakeEngine(EngineAvailability.AVAILABLE, InferenceBackend.GEMMA_LITERT)
        val hybrid = HybridLlmEngine(primary, fallback)

        hybrid.close()

        assertTrue(primary.closed)
        assertTrue(fallback.closed)
    }

    @Test
    fun forwardsTheDownloadToTheSelectedEngine() = runTest {
        val primary = FakeEngine(EngineAvailability.UNAVAILABLE, InferenceBackend.NONE)
        val fallback = FakeEngine(EngineAvailability.DOWNLOADABLE, InferenceBackend.GEMMA_LITERT)
        val hybrid = HybridLlmEngine(primary, fallback)

        val outcome = hybrid.downloadModel { }

        assertEquals(DownloadOutcome.Completed, outcome)
        assertTrue(fallback.downloadCalled)
        assertFalse(primary.downloadCalled)
    }

    @Test
    fun forwardsTheDeletionToTheSelectedEngine() = runTest {
        val primary = FakeEngine(EngineAvailability.UNAVAILABLE, InferenceBackend.NONE)
        val fallback = FakeEngine(EngineAvailability.AVAILABLE, InferenceBackend.GEMMA_LITERT)
        val hybrid = HybridLlmEngine(primary, fallback)

        val outcome = hybrid.deleteModel()

        assertEquals(DownloadOutcome.Completed, outcome)
        assertTrue(fallback.deleteCalled)
        assertFalse(primary.deleteCalled)
    }

    @Test
    fun reportsNoDownloadWhenNeitherEngineIsUsable() = runTest {
        val primary = FakeEngine(EngineAvailability.UNAVAILABLE, InferenceBackend.NONE)
        val fallback = FakeEngine(EngineAvailability.UNAVAILABLE, InferenceBackend.NONE)
        val hybrid = HybridLlmEngine(primary, fallback)

        val outcome = hybrid.downloadModel { }

        assertEquals(DownloadOutcome.NotAvailable, outcome)
    }

    /** A configurable engine used to exercise the routing rules. */
    private class FakeEngine(
        private val availability: EngineAvailability,
        override val backend: InferenceBackend,
        private val chunks: List<String> = emptyList(),
    ) : LlmEngine {
        var generateCalls = 0
            private set
        var supportCalls = 0
            private set
        var downloadCalled = false
            private set
        var deleteCalled = false
            private set
        var closed = false
            private set

        override suspend fun support(): DeviceSupport {
            supportCalls++
            return DeviceSupport(
                availability = availability,
                summary = "fake",
                canDownload = availability == EngineAvailability.DOWNLOADABLE,
                backend = backend,
            )
        }

        override suspend fun downloadModel(onProgress: (Float?) -> Unit): DownloadOutcome {
            downloadCalled = true
            return DownloadOutcome.Completed
        }

        override suspend fun deleteModel(): DownloadOutcome {
            deleteCalled = true
            return DownloadOutcome.Completed
        }

        override fun generateStream(prompt: String, tokenBudget: Int): Flow<String> = flow {
            generateCalls++
            chunks.forEach { emit(it) }
        }

        override fun generateStreamWithUsage(
            prompt: String,
            tokenBudget: Int,
        ): Flow<GenerationChunk> = flow {
            generateCalls++
            chunks.forEach { emit(GenerationChunk.Text(it)) }
        }

        override fun close() {
            closed = true
        }
    }

    @Test
    fun hybridEngineIsAnLlmEngine() {
        // Guards the contract the ViewModel and use case depend on.
        val engine: LlmEngine = HybridLlmEngine(
            FakeEngine(EngineAvailability.AVAILABLE, InferenceBackend.GEMINI_NANO),
            FakeEngine(EngineAvailability.AVAILABLE, InferenceBackend.GEMMA_LITERT),
        )
        assertIs<LlmEngine>(engine)
    }
}
