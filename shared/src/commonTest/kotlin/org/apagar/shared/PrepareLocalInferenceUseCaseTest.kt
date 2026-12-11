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
import org.apagar.shared.domain.service.LlmEngine
import org.apagar.shared.domain.usecase.PrepareLocalInferenceUseCase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class PrepareLocalInferenceUseCaseTest {

    private class RecordingLlmEngine(
        private val support: DeviceSupport = DeviceSupport(EngineAvailability.AVAILABLE, "ok"),
        private val chunks: List<String> = emptyList(),
        private val downloadOutcome: DownloadOutcome = DownloadOutcome.Completed,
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

        override suspend fun warmUp() {
            warmUpCalls++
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
        assertEquals(
            LlmGenerationResult.Success("Hola mundo"),
            assertIs<LocalGenerationEvent.Done>(result[2]).result,
        )
        assertEquals(1, engine.generateCalls)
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
