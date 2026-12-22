package org.apagar.shared.domain.usecase

import kotlin.time.Duration
import kotlin.time.TimeSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow
import org.apagar.shared.domain.model.DeviceSupport
import org.apagar.shared.domain.model.DownloadOutcome
import org.apagar.shared.domain.model.EngineAvailability
import org.apagar.shared.domain.model.InferenceMetrics
import org.apagar.shared.domain.model.LlmGenerationResult
import org.apagar.shared.domain.model.LocalGenerationEvent
import org.apagar.shared.domain.model.TokenHeuristic
import org.apagar.shared.domain.service.GenerationChunk
import org.apagar.shared.domain.service.LlmEngine

/**
 * Gates a prompt before it reaches the on-device engine and streams the response back.
 *
 * The app is local-only, so there is no cloud fallback: when the estimated prompt size exceeds
 * [tokenBudget] the use case yields [LlmGenerationResult.PromptTooLong] and never calls the engine,
 * letting the UI ask the user to reduce the problem.
 *
 * While the model writes, the use case measures how long generation has taken so far, so the UI
 * can show a live throughput figure. When the engine reports authoritative token counts — ML Kit
 * does, through `UsageMetadata` — the final result carries the exact numbers instead of estimates.
 */
class PrepareLocalInferenceUseCase(private val engine: LlmEngine) {

    suspend fun support(): DeviceSupport = engine.support()

    suspend fun downloadModel(onProgress: (Float?) -> Unit): DownloadOutcome =
        engine.downloadModel(onProgress)

    /**
     * Removes the downloaded model, reclaiming the space it occupies.
     *
     * The model is hundreds of megabytes to a few gigabytes, so a user who no longer wants
     * on-device inference needs a way to give that space back.
     */
    suspend fun deleteModel(): DownloadOutcome = engine.deleteModel()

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
        val startedAt = TimeSource.Monotonic.markNow()
        var firstTokenAt: Duration? = null
        var last = ""
        var reportedOutputTokens: Int? = null
        var reportedPromptTokens: Int? = null

        engine.generateStreamWithUsage(prompt, tokenBudget).collect { chunk ->
            when (chunk) {
                is GenerationChunk.Text -> {
                    if (chunk.text.isEmpty()) return@collect
                    last = chunk.text
                    if (firstTokenAt == null) {
                        firstTokenAt = startedAt.elapsedNow()
                    }
                    // During streaming the platform has not reported token counts yet, so the live
                    // figure uses the character heuristic and is marked as an estimate.
                    emit(
                        LocalGenerationEvent.Partial(
                            text = chunk.text,
                            metrics = InferenceMetrics(
                                outputTokens = TokenHeuristic.estimate(chunk.text),
                                duration = startedAt.elapsedNow(),
                                timeToFirstToken = firstTokenAt,
                                tokensAreEstimated = true,
                            ),
                        ),
                    )
                }

                is GenerationChunk.Usage -> {
                    reportedOutputTokens = chunk.outputTokens
                    reportedPromptTokens = chunk.promptTokens
                }
            }
        }

        val metrics = buildMetrics(
            text = last,
            duration = startedAt.elapsedNow(),
            timeToFirstToken = firstTokenAt,
            reportedOutputTokens = reportedOutputTokens,
            reportedPromptTokens = reportedPromptTokens,
        )
        emit(doneEvent(outcomeFor(last, metrics)))
    }

    /**
     * Prefers the platform's own token counts and falls back to the character heuristic when the
     * platform reports none (the browser Prompt API).
     */
    private fun buildMetrics(
        text: String,
        duration: Duration,
        timeToFirstToken: Duration?,
        reportedOutputTokens: Int?,
        reportedPromptTokens: Int?,
    ): InferenceMetrics {
        val authoritative = reportedOutputTokens != null
        return InferenceMetrics(
            outputTokens = reportedOutputTokens ?: TokenHeuristic.estimate(text),
            promptTokens = reportedPromptTokens,
            duration = duration,
            timeToFirstToken = timeToFirstToken,
            tokensAreEstimated = !authoritative,
        )
    }

    /** A stream that produced no text is either a missing model or an empty response. */
    private suspend fun outcomeFor(
        streamedText: String,
        metrics: InferenceMetrics,
    ): LlmGenerationResult = when {
        streamedText.isNotEmpty() -> LlmGenerationResult.Success(
            text = streamedText,
            tokensUsed = metrics.outputTokens,
            metrics = metrics,
        )

        engine.support().availability != EngineAvailability.AVAILABLE ->
            LlmGenerationResult.ModelUnavailable

        else -> LlmGenerationResult.Failed("El modelo devolvió una respuesta vacía")
    }

    private fun doneEvent(result: LlmGenerationResult): LocalGenerationEvent =
        LocalGenerationEvent.Done(result)

    companion object {
        /** On-device requests are capped at 4000 tokens across Gemini Nano surfaces. */
        const val DEFAULT_TOKEN_BUDGET = 4_000

        /** Cheap upper-bound estimate: ~4 characters per token, rounded up. */
        fun estimateTokens(text: String): Int = TokenHeuristic.estimate(text)
    }
}

