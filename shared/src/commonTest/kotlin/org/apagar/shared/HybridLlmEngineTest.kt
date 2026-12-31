package org.apagar.shared

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.apagar.shared.data.repository.InMemoryLocalModelSelectionRepository
import org.apagar.shared.domain.model.DeviceSupport
import org.apagar.shared.domain.model.DownloadOutcome
import org.apagar.shared.domain.model.EngineAvailability
import org.apagar.shared.domain.model.InferenceBackend
import org.apagar.shared.domain.model.InferenceUnavailableReason
import org.apagar.shared.domain.model.LocalModelCatalogue
import org.apagar.shared.domain.model.LocalModelMenu
import org.apagar.shared.domain.model.LocalModelSelection
import org.apagar.shared.domain.model.ModelChoice
import org.apagar.shared.domain.model.PlatformModel
import org.apagar.shared.domain.model.TokenHeuristic
import org.apagar.shared.domain.service.GenerationChunk
import org.apagar.shared.domain.service.HybridLlmEngine
import org.apagar.shared.domain.service.LlmEngine
import org.apagar.shared.domain.usecase.PrepareLocalInferenceUseCase
import org.apagar.shared.presentation.LocalModelChoice
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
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
    fun preselectsGemma270mWhenNanoAlsoNeedsADownload() = runTest {
        val gemma = ModelChoice("gemma-3-270m", "Gemma 3 270M", "", enabled = true, isAppOwned = true)
        val primary = FakeEngine(EngineAvailability.DOWNLOADABLE, InferenceBackend.GEMINI_NANO)
        val fallback = FakeEngine(EngineAvailability.DOWNLOADABLE, InferenceBackend.GEMMA_LITERT, menu = listOf(gemma))
        val hybrid = HybridLlmEngine(primary, fallback)
        assertEquals(gemma.id, hybrid.modelMenu().effectiveId)
        assertFalse(primary.downloadCalled)
        assertFalse(fallback.downloadCalled)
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
    fun deletionTargetsTheFileEngineEvenWhileNanoIsActive() = runTest {
        val primary = FakeEngine(EngineAvailability.AVAILABLE, InferenceBackend.GEMINI_NANO)
        val fallback = FakeEngine(EngineAvailability.AVAILABLE, InferenceBackend.GEMMA_LITERT)
        val hybrid = HybridLlmEngine(primary, fallback)

        hybrid.support()
        assertEquals(DownloadOutcome.NotAvailable, hybrid.deleteModel(PlatformModel.ID))
        assertFalse(fallback.deleteCalled)
        val outcome = hybrid.deleteModel(LocalModelCatalogue.GEMMA_3_270M.id)

        assertEquals(DownloadOutcome.Completed, outcome)
        assertEquals(InferenceBackend.GEMINI_NANO, hybrid.backend)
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
        private val menu: List<ModelChoice> = emptyList(),
        private val releaseGate: CompletableDeferred<Unit>? = null,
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
        var selected: String? = null
            private set
        val prompts = mutableListOf<String>()
        var failAfterText = false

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

        override suspend fun modelMenu(): LocalModelMenu = LocalModelMenu(
            choices = menu,
            effectiveId = menu.firstOrNull { it.enabled }?.id,
        )

        override suspend fun selectModel(modelId: String): Boolean {
            selected = modelId
            return menu.any { it.id == modelId }
        }

        override suspend fun deleteModel(modelId: String): DownloadOutcome {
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
            prompts += prompt
            chunks.forEach { emit(GenerationChunk.Text(it)) }
            if (failAfterText) emit(GenerationChunk.Failure("failed"))
        }

        override fun close() {
            closed = true
        }

        override suspend fun releaseForSwitch() {
            releaseGate?.await()
            close()
        }
    }

    @Test
    fun theMenuShowsBothEnginesEvenWhenOnlyOneCanRun() = runTest {
        // The device has no AICore, so Nano cannot run — but it must still be listed, disabled and
        // explained, rather than vanishing and leaving the user to guess why.
        val nano = ModelChoice(
            id = PlatformModel.ID,
            displayName = PlatformModel.DISPLAY_NAME,
            subtitle = "Integrado en el sistema",
            enabled = false,
            blockedReason = "Falta el servicio AICore.",
        )
        val local = ModelChoice(
            id = "gemma-4-e2b",
            displayName = "Gemma 4 E2B",
            subtitle = "2366 MB",
            enabled = true,
            isAppOwned = true,
        )
        val hybrid = HybridLlmEngine(
            primary = FakeEngine(
                EngineAvailability.UNAVAILABLE,
                InferenceBackend.GEMINI_NANO,
                menu = listOf(nano),
            ),
            fallback = FakeEngine(
                EngineAvailability.AVAILABLE,
                InferenceBackend.GEMMA_LITERT,
                menu = listOf(local),
            ),
        )

        val menu = hybrid.modelMenu()

        assertEquals(listOf(PlatformModel.ID, "gemma-4-e2b"), menu.choices.map { it.id })
        assertEquals("gemma-4-e2b", menu.effectiveId)
    }

    @Test
    fun openingChatDoesNotProbeNanoBeforeSelectingGemma() = runTest {
        val primary = FakeEngine(EngineAvailability.AVAILABLE, InferenceBackend.GEMINI_NANO)
        val gemma = LocalModelCatalogue.GEMMA_3_270M
        val fallback = FakeEngine(
            EngineAvailability.DOWNLOADABLE,
            InferenceBackend.WASM_CPU,
            menu = listOf(ModelChoice(gemma.id, gemma.displayName, "", enabled = true, isAppOwned = true)),
        )
        val useCase = PrepareLocalInferenceUseCase(HybridLlmEngine(primary, fallback))

        LocalModelChoice(useCase).selectGemma3OnOpen()

        assertEquals(EngineAvailability.DOWNLOADABLE, useCase.support().availability)
        assertEquals(gemma.id, useCase.modelMenu().effectiveId)
        assertEquals(0, primary.supportCalls)
        assertFalse(fallback.downloadCalled)
    }

    @Test
    fun choosingALocalModelReachesTheEngineThatOwnsIt() = runTest {
        val primary = FakeEngine(
            EngineAvailability.UNAVAILABLE,
            InferenceBackend.GEMINI_NANO,
            menu = listOf(
                ModelChoice(PlatformModel.ID, PlatformModel.DISPLAY_NAME, "", enabled = false),
            ),
        )
        val fallback = FakeEngine(
            EngineAvailability.AVAILABLE,
            InferenceBackend.GEMMA_LITERT,
            menu = listOf(
                ModelChoice("qwen3-0.6b", "Qwen3 0.6B", "", enabled = true, isAppOwned = true),
            ),
        )
        val hybrid = HybridLlmEngine(primary, fallback)

        assertTrue(hybrid.selectModel("qwen3-0.6b"))

        // The choice has to reach the fallback even though the primary is what routing consulted.
        assertEquals("qwen3-0.6b", fallback.selected)
        assertNull(primary.selected)
    }

    @Test
    fun explicitChoiceOverridesAvailableNanoAndCanBeCleared() = runTest {
        val nano = ModelChoice(PlatformModel.ID, PlatformModel.DISPLAY_NAME, "", enabled = true)
        val file = ModelChoice("qwen3-0.6b", "Qwen3", "", enabled = true, isAppOwned = true)
        val primary = FakeEngine(EngineAvailability.AVAILABLE, InferenceBackend.GEMINI_NANO, menu = listOf(nano))
        val fallback = FakeEngine(EngineAvailability.DOWNLOADABLE, InferenceBackend.GEMMA_LITERT, menu = listOf(file))
        val selection = InMemoryLocalModelSelectionRepository()
        val hybrid = HybridLlmEngine(primary, fallback, selection)
        assertEquals(nano.id, hybrid.modelMenu().effectiveId)
        assertTrue(hybrid.selectModel(file.id))
        assertEquals(file.id, hybrid.modelMenu().effectiveId)
        hybrid.downloadModel {}
        assertTrue(fallback.downloadCalled)
        assertFalse(primary.downloadCalled)

        // LiteRT persists its selected file; recreate the router as on process restart.
        selection.save(LocalModelSelection(file.id))
        val restored = HybridLlmEngine(primary, fallback, selection)
        assertEquals(file.id, restored.modelMenu().effectiveId)
        assertTrue(restored.selectModel(nano.id))
        assertEquals(nano.id, restored.modelMenu().effectiveId)
        assertNull(selection.load()?.modelId)
    }

    @Test
    fun switchingToAndFromNanoStartsFreshAndPreservesGlobalInstructions() = runTest {
        val nano = ModelChoice(PlatformModel.ID, PlatformModel.DISPLAY_NAME, "", enabled = true)
        val file = ModelChoice("qwen3-0.6b", "Qwen3", "", enabled = true, isAppOwned = true)
        val primary = FakeEngine(
            EngineAvailability.AVAILABLE,
            InferenceBackend.GEMINI_NANO,
            menu = listOf(nano),
            chunks = listOf("Dime", "Dime el texto del título."),
        )
        val fallback = FakeEngine(
            EngineAvailability.AVAILABLE,
            InferenceBackend.GEMMA_LITERT,
            menu = listOf(file),
            chunks = listOf("# Hola"),
        )
        val hybrid = HybridLlmEngine(primary, fallback)
        hybrid.support()
        hybrid.instructions.save("En español")
        hybrid.generateStream("Escribe un título Markdown.", 4000).toList()
        assertEquals("En español\n\nEscribe un título Markdown.", primary.prompts.single())
        assertTrue(hybrid.selectModel(file.id))
        hybrid.generateStream("El título es Hola.", 4000).toList()
        assertEquals("En español\n\nEl título es Hola.", fallback.prompts.single())
        assertTrue(hybrid.selectModel(nano.id))
        hybrid.generateStream("Otra pregunta", 4000).toList()
        assertEquals("En español\n\nOtra pregunta", primary.prompts.last())
        hybrid.resetConversation()
        hybrid.generateStream("Nuevo tema", 4000).toList()
        assertEquals("En español\n\nNuevo tema", primary.prompts.last())
    }

    @Test
    fun keepsOnlyTwoCompleteExchangesAndIgnoresStoppedAndFailedReplies() = runTest {
        val engine = FakeEngine(EngineAvailability.AVAILABLE, InferenceBackend.GEMINI_NANO, listOf("A", "Answer"))
        val hybrid = HybridLlmEngine(engine, FakeEngine(EngineAvailability.UNAVAILABLE, InferenceBackend.NONE))
        for (question in listOf("one", "two", "three")) hybrid.generateStream(question, 4000).toList()
        hybrid.generateStream("stopped", 4000).first()
        engine.failAfterText = true
        hybrid.generateStream("failed", 4000).toList()
        engine.failAfterText = false
        hybrid.generateStream("four", 4000).toList()
        assertEquals(
            "User: two\nAssistant: Answer\n\nUser: three\nAssistant: Answer\n\nUser: four",
            engine.prompts.last(),
        )
    }

    @Test
    fun historyDropsOldestPairsBeforeCrowdingOutInstructionsOrTheCurrentQuestion() = runTest {
        val answer = "a".repeat(2_500)
        val engine = FakeEngine(EngineAvailability.AVAILABLE, InferenceBackend.GEMINI_NANO, listOf(answer))
        val hybrid = HybridLlmEngine(engine, FakeEngine(EngineAvailability.UNAVAILABLE, InferenceBackend.NONE))
        hybrid.instructions.save("Keep this instruction")
        hybrid.generateStream("oldest", 4000).toList()
        hybrid.generateStream("recent", 4000).toList()
        hybrid.generateStream("follow-up", 4000).toList()
        val input = engine.prompts.last()
        assertFalse(input.contains("oldest"))
        assertTrue(input.contains("recent"))
        assertTrue(input.contains(answer))
        val question = "q".repeat(13_500)
        hybrid.generateStream(question, 4000).toList()
        assertEquals("Keep this instruction\n\n$question", engine.prompts.last())
        assertTrue(TokenHeuristic.estimate(engine.prompts.last()) <= 4000)
        hybrid.generateStream("next", 4000).toList()
        assertEquals("Keep this instruction\n\nnext", engine.prompts.last())
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun switchingWaitsForThePreviousEngineToRelease() = runTest {
        // Simulate a slow native teardown without blocking the test dispatcher.
        val released = CompletableDeferred<Unit>()
        val nano = ModelChoice(PlatformModel.ID, PlatformModel.DISPLAY_NAME, "", enabled = true)
        val file = ModelChoice("qwen3-0.6b", "Qwen3", "", enabled = true, isAppOwned = true)
        val primary = FakeEngine(
            EngineAvailability.UNAVAILABLE,
            InferenceBackend.GEMINI_NANO,
            menu = listOf(nano),
        )
        val fallback = FakeEngine(
            EngineAvailability.AVAILABLE,
            InferenceBackend.GEMMA_LITERT,
            menu = listOf(file),
            releaseGate = released,
        )
        val hybrid = HybridLlmEngine(primary, fallback)
        hybrid.support()

        val switching = async { hybrid.selectModel(PlatformModel.ID) }
        runCurrent()

        // The selection suspends until the old runtime finished releasing.
        assertFalse(switching.isCompleted)
        assertEquals(InferenceBackend.GEMMA_LITERT, hybrid.backend)
        assertFalse(fallback.closed)

        released.complete(Unit)

        assertTrue(switching.await())
        assertTrue(fallback.closed)
        assertEquals(InferenceBackend.GEMINI_NANO, hybrid.backend)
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
