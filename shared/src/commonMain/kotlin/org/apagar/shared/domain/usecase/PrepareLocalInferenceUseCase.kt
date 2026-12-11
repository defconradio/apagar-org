package org.apagar.shared.domain.usecase

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow
import org.apagar.shared.domain.model.DeviceSupport
import org.apagar.shared.domain.model.DownloadOutcome
import org.apagar.shared.domain.model.EngineAvailability
import org.apagar.shared.domain.model.LlmGenerationResult
import org.apagar.shared.domain.model.LocalGenerationEvent
import org.apagar.shared.domain.service.LlmEngine

/**
 * Gates a prompt before it reaches the on-device engine and streams the response back.
 *
 * The app is local-only, so there is no cloud fallback: when the estimated prompt size exceeds
 * [tokenBudget] the use case yields [LlmGenerationResult.PromptTooLong] and never calls the engine,
 * letting the UI ask the user to reduce the problem.
 */
class PrepareLocalInferenceUseCase(private val engine: LlmEngine) {

    suspend fun support(): DeviceSupport = engine.support()

    suspend fun downloadModel(onProgress: (Float?) -> Unit): DownloadOutcome =
        engine.downloadModel(onProgress)

    /**
     * Prepares the on-device model for an imminent request. Safe to call repeatedly; the engine decides
     * whether it has anything to do.
     */
    suspend fun warmUp() = engine.warmUp()

    /** Releases platform resources held for inference. */
    fun close() = engine.close()

    /**
     * Streams a response as [LocalGenerationEvent]s: [LocalGenerationEvent.Partial] snapshots while the
     * model writes, then exactly one [LocalGenerationEvent.Done] carrying the terminal result. The
     * budget gate runs before any token is generated, so an over-budget prompt produces a single
     * [LocalGenerationEvent.Done] and never reaches the engine.
     */
    operator fun invoke(
        prompt: String,
        tokenBudget: Int = DEFAULT_TOKEN_BUDGET,
    ): Flow<LocalGenerationEvent> = flow {
        val trimmed = prompt.trim()
        when {
            trimmed.isEmpty() ->
                emit(doneEvent(LlmGenerationResult.Failed("Empty prompt")))

            estimateTokens(trimmed) > tokenBudget -> {
                val estimated = estimateTokens(trimmed)
                emit(doneEvent(LlmGenerationResult.PromptTooLong(estimated, tokenBudget)))
            }

            else -> emitEngineEvents(trimmed, tokenBudget)
        }
    }

    private suspend fun FlowCollector<LocalGenerationEvent>.emitEngineEvents(
        prompt: String,
        tokenBudget: Int,
    ) {
        var last = ""
        engine.generateStream(prompt, tokenBudget).collect { snapshot ->
            last = snapshot
            if (snapshot.isNotEmpty()) emit(LocalGenerationEvent.Partial(snapshot))
        }
        emit(doneEvent(outcomeFor(last)))
    }

    /** A stream that produced no text is either a missing model or an empty response. */
    private suspend fun outcomeFor(streamedText: String): LlmGenerationResult = when {
        streamedText.isNotEmpty() -> LlmGenerationResult.Success(streamedText)
        engine.support().availability != EngineAvailability.AVAILABLE ->
            LlmGenerationResult.ModelUnavailable
        else -> LlmGenerationResult.Failed("El modelo devolvió una respuesta vacía")
    }

    private fun doneEvent(result: LlmGenerationResult): LocalGenerationEvent =
        LocalGenerationEvent.Done(result)

    companion object {
        /** On-device requests are capped at 4000 tokens across Gemini Nano surfaces. */
        const val DEFAULT_TOKEN_BUDGET = 4_000

        private const val CHARS_PER_TOKEN = 4

        /** Cheap upper-bound estimate: ~4 characters per token, rounded up. */
        fun estimateTokens(text: String): Int =
            (text.length + CHARS_PER_TOKEN - 1) / CHARS_PER_TOKEN
    }
}
