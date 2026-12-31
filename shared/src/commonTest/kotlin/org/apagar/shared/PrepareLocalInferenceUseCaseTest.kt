package org.apagar.shared

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.apagar.shared.domain.model.DeviceSupport
import org.apagar.shared.domain.model.DownloadOutcome
import org.apagar.shared.domain.model.EngineAvailability
import org.apagar.shared.domain.model.LlmGenerationResult
import org.apagar.shared.domain.model.LocalGenerationEvent
import org.apagar.shared.domain.service.GenerationChunk
import org.apagar.shared.domain.service.LlmEngine
import org.apagar.shared.domain.usecase.PrepareLocalInferenceUseCase
import kotlin.test.Test
import kotlin.time.Duration
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class PrepareLocalInferenceUseCaseTest {

    private class RecordingLlmEngine(
        private val support: DeviceSupport = DeviceSupport(EngineAvailability.AVAILABLE, "ok"),
        private val chunks: List<String> = emptyList(),
        private val downloadOutcome: DownloadOutcome = DownloadOutcome.Completed,
        private val reportedOutputTokens: Int? = null,
        private val reportedPromptTokens: Int? = null,
    ) : LlmEngine {
        var generateCalls = 0
            private set
        var downloadCalls = 0
            private set
        var warmUpCalls = 0
            private set

        override suspend fun support(): DeviceSupport = support

        override suspend fun downloadModel(onProgress: (Float?) -> Unit): DownloadOutcome {
            downloadCalls++
            return downloadOutcome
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
            if (reportedOutputTokens != null || reportedPromptTokens != null) {
                emit(
                    GenerationChunk.Usage(
                        outputTokens = reportedOutputTokens,
                        promptTokens = reportedPromptTokens,
                    ),
                )
            }
        }

        override suspend fun warmUp(): Boolean {
            warmUpCalls++
            return true
        }
    }

    private suspend fun events(
        engine: RecordingLlmEngine,
        prompt: String,
        tokenBudget: Int = 100,
    ): List<LocalGenerationEvent> =
        PrepareLocalInferenceUseCase(engine)(prompt, tokenBudget).toList()

    @Test
    fun streamsPartialSnapshotsThenSuccessWhenPromptIsWithinBudget() = runTest {
        val engine = RecordingLlmEngine(chunks = listOf("Hola", "Hola mundo"))
        val result = events(engine, "  prompt corto  ")

        assertEquals(3, result.size)
        assertEquals("Hola", assertIs<LocalGenerationEvent.Partial>(result[0]).text)
        assertEquals("Hola mundo", assertIs<LocalGenerationEvent.Partial>(result[1]).text)
        val success = assertIs<LlmGenerationResult.Success>(
            assertIs<LocalGenerationEvent.Done>(result[2]).result,
        )
        assertEquals("Hola mundo", success.text)
        // "Hola mundo" is 10 characters, so the heuristic estimates 3 tokens.
        assertEquals(3, success.tokensUsed)
        assertNotNull(success.metrics)
        assertEquals(1, engine.generateCalls)
    }

    @Test
    fun partialSnapshotsCarryLiveThroughputWhileStreaming() = runTest {
        val engine = RecordingLlmEngine(chunks = listOf("Hola", "Hola mundo"))
        val result = events(engine, "hola")

        val partial = assertIs<LocalGenerationEvent.Partial>(result[0])
        val metrics = assertNotNull(partial.metrics)
        assertEquals(1, metrics.outputTokens)
        // The figure is a heuristic until the platform reports real counts.
        assertTrue(metrics.tokensAreEstimated)
        // The duration is measured, not assumed, so it is never negative.
        assertTrue(metrics.duration >= Duration.ZERO, metrics.duration.toString())
        assertNotNull(metrics.timeToFirstToken)
    }

    @Test
    fun platformReportedTokensOverrideTheHeuristicEstimate() = runTest {
        val engine = RecordingLlmEngine(
            chunks = listOf("Hola mundo"),
            reportedOutputTokens = 42,
            reportedPromptTokens = 7,
        )
        val result = events(engine, "hola")

        val success = assertIs<LlmGenerationResult.Success>(
            assertIs<LocalGenerationEvent.Done>(result[1]).result,
        )
        assertEquals(42, success.tokensUsed)
        val metrics = assertNotNull(success.metrics)
        assertEquals(42, metrics.outputTokens)
        assertEquals(7, metrics.promptTokens)
        // Authoritative counts are not estimates.
        assertFalse(metrics.tokensAreEstimated)
    }

    @Test
    fun rejectsOverBudgetPromptWithoutCallingEngine() = runTest {
        val engine = RecordingLlmEngine()
        val result = events(engine, "a".repeat(16_004), tokenBudget = 4_000)

        // 4001 tokens == 16004 characters under the ~4 chars/token estimate.
        assertEquals(1, result.size)
        val tooLong = assertIs<LlmGenerationResult.PromptTooLong>(
            assertIs<LocalGenerationEvent.Done>(result[0]).result,
        )
        assertEquals(4_001, tooLong.estimatedTokens)
        assertEquals(4_000, tooLong.budget)
        assertEquals(0, engine.generateCalls)
    }

    @Test
    fun blankPromptFailsFastWithoutCallingEngine() = runTest {
        val engine = RecordingLlmEngine()
        val result = events(engine, "   ")

        assertEquals(1, result.size)
        assertIs<LlmGenerationResult.Failed>(
            assertIs<LocalGenerationEvent.Done>(result[0]).result,
        )
        assertEquals(0, engine.generateCalls)
    }

    @Test
    fun emptyStreamYieldsModelUnavailableWhenModelIsMissing() = runTest {
        val engine = RecordingLlmEngine(
            support = DeviceSupport(EngineAvailability.UNAVAILABLE, "sin modelo"),
        )
        val result = events(engine, "hola")

        assertEquals(EngineAvailability.UNAVAILABLE, engine.support().availability)
        assertEquals(1, result.size)
        assertEquals(
            LlmGenerationResult.ModelUnavailable,
            assertIs<LocalGenerationEvent.Done>(result[0]).result,
        )
        assertFalse(result.any { it is LocalGenerationEvent.Partial })
    }

    @Test
    fun forwardsSupportDownloadAndWarmUpToEngine() = runTest {
        val engine = RecordingLlmEngine(
            support = DeviceSupport(EngineAvailability.DOWNLOADABLE, "descargable", canDownload = true),
        )
        val useCase = PrepareLocalInferenceUseCase(engine)

        val support = useCase.support()
        assertTrue(support.canDownload)
        assertEquals(DownloadOutcome.Completed, useCase.downloadModel {})
        assertEquals(1, engine.downloadCalls)

        useCase.warmUp()
        assertEquals(1, engine.warmUpCalls)
    }

    @Test
    fun estimateTokensRoundsUp() {
        assertEquals(0, PrepareLocalInferenceUseCase.estimateTokens(""))
        assertEquals(1, PrepareLocalInferenceUseCase.estimateTokens("a"))
        assertEquals(1, PrepareLocalInferenceUseCase.estimateTokens("abcd"))
        assertEquals(2, PrepareLocalInferenceUseCase.estimateTokens("abcde"))
    }
}
