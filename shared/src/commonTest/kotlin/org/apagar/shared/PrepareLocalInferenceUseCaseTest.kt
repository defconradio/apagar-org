package org.apagar.shared

import kotlinx.coroutines.test.runTest
import org.apagar.shared.domain.model.DeviceSupport
import org.apagar.shared.domain.model.DownloadOutcome
import org.apagar.shared.domain.model.EngineAvailability
import org.apagar.shared.domain.model.LlmGenerationResult
import org.apagar.shared.domain.service.LlmEngine
import org.apagar.shared.domain.usecase.PrepareLocalInferenceUseCase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class PrepareLocalInferenceUseCaseTest {

    private class RecordingLlmEngine(
        private val support: DeviceSupport = DeviceSupport(EngineAvailability.AVAILABLE, "ok"),
        private val result: LlmGenerationResult = LlmGenerationResult.Success("ok"),
        private val downloadOutcome: DownloadOutcome = DownloadOutcome.Completed,
    ) : LlmEngine {
        var generateCalls = 0
            private set
        var downloadCalls = 0
            private set

        override suspend fun support(): DeviceSupport = support

        override suspend fun downloadModel(onProgress: (Float?) -> Unit): DownloadOutcome {
            downloadCalls++
            return downloadOutcome
        }

        override suspend fun generate(prompt: String, tokenBudget: Int): LlmGenerationResult {
            generateCalls++
            return result
        }
    }

    @Test
    fun delegatesToEngineWhenPromptIsWithinBudget() = runTest {
        val engine = RecordingLlmEngine(result = LlmGenerationResult.Success("hola"))
        val useCase = PrepareLocalInferenceUseCase(engine)

        val result = useCase("  prompt corto  ", tokenBudget = 100)

        assertEquals(LlmGenerationResult.Success("hola"), result)
        assertEquals(1, engine.generateCalls)
    }

    @Test
    fun rejectsOverBudgetPromptWithoutCallingEngine() = runTest {
        val engine = RecordingLlmEngine()
        val useCase = PrepareLocalInferenceUseCase(engine)

        // 4001 tokens == 16004 characters under the ~4 chars/token estimate.
        val result = useCase("a".repeat(16_004), tokenBudget = 4_000)

        val tooLong = assertIs<LlmGenerationResult.PromptTooLong>(result)
        assertEquals(4_001, tooLong.estimatedTokens)
        assertEquals(4_000, tooLong.budget)
        assertEquals(0, engine.generateCalls)
    }

    @Test
    fun blankPromptFailsFast() = runTest {
        val engine = RecordingLlmEngine()
        val useCase = PrepareLocalInferenceUseCase(engine)

        assertIs<LlmGenerationResult.Failed>(useCase("   "))
        assertEquals(0, engine.generateCalls)
    }

    @Test
    fun surfacesModelUnavailableFromEngine() = runTest {
        val engine = RecordingLlmEngine(
            support = DeviceSupport(EngineAvailability.UNAVAILABLE, "sin modelo"),
            result = LlmGenerationResult.ModelUnavailable,
        )
        val useCase = PrepareLocalInferenceUseCase(engine)

        assertEquals(EngineAvailability.UNAVAILABLE, useCase.support().availability)
        assertIs<LlmGenerationResult.ModelUnavailable>(useCase("hola"))
        assertTrue(engine.generateCalls == 1)
    }

    @Test
    fun forwardsSupportAndDownloadToEngine() = runTest {
        val engine = RecordingLlmEngine(
            support = DeviceSupport(EngineAvailability.DOWNLOADABLE, "descargable", canDownload = true),
        )
        val useCase = PrepareLocalInferenceUseCase(engine)

        val support = useCase.support()
        assertTrue(support.canDownload)
        assertEquals(DownloadOutcome.Completed, useCase.downloadModel {})
        assertEquals(1, engine.downloadCalls)
    }

    @Test
    fun estimateTokensRoundsUp() {
        assertEquals(0, PrepareLocalInferenceUseCase.estimateTokens(""))
        assertEquals(1, PrepareLocalInferenceUseCase.estimateTokens("a"))
        assertEquals(1, PrepareLocalInferenceUseCase.estimateTokens("abcd"))
        assertEquals(2, PrepareLocalInferenceUseCase.estimateTokens("abcde"))
    }
}
