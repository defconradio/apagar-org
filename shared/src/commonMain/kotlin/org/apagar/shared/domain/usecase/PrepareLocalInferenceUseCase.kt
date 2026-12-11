package org.apagar.shared.domain.usecase

import org.apagar.shared.domain.model.DeviceSupport
import org.apagar.shared.domain.model.DownloadOutcome
import org.apagar.shared.domain.model.LlmGenerationResult
import org.apagar.shared.domain.service.LlmEngine

/**
 * Gates a prompt before it reaches the on-device engine.
 *
 * The app is local-only, so there is no cloud fallback: when the estimated prompt size exceeds
 * [tokenBudget] the use case returns [LlmGenerationResult.PromptTooLong] and never calls the engine,
 * letting the UI ask the user to reduce the problem.
 */
class PrepareLocalInferenceUseCase(private val engine: LlmEngine) {

    suspend fun support(): DeviceSupport = engine.support()

    suspend fun downloadModel(onProgress: (Float?) -> Unit): DownloadOutcome =
        engine.downloadModel(onProgress)

    suspend operator fun invoke(
        prompt: String,
        tokenBudget: Int = DEFAULT_TOKEN_BUDGET,
    ): LlmGenerationResult {
        val trimmed = prompt.trim()
        val estimatedTokens = estimateTokens(trimmed)
        return when {
            trimmed.isEmpty() -> LlmGenerationResult.Failed("Empty prompt")
            estimatedTokens > tokenBudget ->
                LlmGenerationResult.PromptTooLong(estimatedTokens = estimatedTokens, budget = tokenBudget)
            else -> engine.generate(trimmed, tokenBudget)
        }
    }

    companion object {
        /** On-device requests are capped at 4000 tokens across Gemini Nano surfaces. */
        const val DEFAULT_TOKEN_BUDGET = 4_000

        private const val CHARS_PER_TOKEN = 4

        /** Cheap upper-bound estimate: ~4 characters per token, rounded up. */
        fun estimateTokens(text: String): Int =
            (text.length + CHARS_PER_TOKEN - 1) / CHARS_PER_TOKEN
    }
}
