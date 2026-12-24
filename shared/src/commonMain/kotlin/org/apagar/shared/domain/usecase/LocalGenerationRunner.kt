package org.apagar.shared.domain.usecase

import kotlin.time.Duration
import kotlin.time.TimeSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow
import org.apagar.shared.domain.model.CpuTiming
import org.apagar.shared.domain.model.EngineAvailability
import org.apagar.shared.domain.model.InferenceMetrics
import org.apagar.shared.domain.model.LlmGenerationResult
import org.apagar.shared.domain.model.LocalGenerationEvent
import org.apagar.shared.domain.model.TokenHeuristic
import org.apagar.shared.domain.service.GenerationChunk
import org.apagar.shared.domain.service.LlmEngine

/**
 * Runs one generation and turns the engine's token stream into domain events.
 *
 * This is the part of the local-inference flow that measures: it records when the first token
 * arrived and how long the whole generation took, so the UI can show a live throughput figure
 * while the model is still writing.
 *
 * It lives apart from [PrepareLocalInferenceUseCase] so the use case stays a thin gate in front of
 * the engine and each piece can be reasoned about on its own.
 */
class LocalGenerationRunner(private val engine: LlmEngine) {

    /**
     * Streams a response as [LocalGenerationEvent]s: [LocalGenerationEvent.Partial] snapshots while
     * the model writes, then exactly one [LocalGenerationEvent.Done] carrying the terminal result.
     */
    fun run(prompt: String, tokenBudget: Int): Flow<LocalGenerationEvent> = flow {
        val startedAt = TimeSource.Monotonic.markNow()
        var firstTokenAt: Duration? = null
        var last = ""
        var reportedOutputTokens: Int? = null
        var reportedPromptTokens: Int? = null
        var cpu: CpuTiming? = null
        var failure: LlmGenerationResult.Failed? = null

        engine.generateStreamWithUsage(prompt, tokenBudget).collect { chunk ->
            when (chunk) {
                is GenerationChunk.Failure -> failure = LlmGenerationResult.Failed(chunk.message)
                is GenerationChunk.Text -> {
                    if (chunk.text.isEmpty()) return@collect
                    last = chunk.text
                    if (firstTokenAt == null) {
                        firstTokenAt = startedAt.elapsedNow()
                    }
                    reportedOutputTokens = chunk.outputTokens
                    emit(
                        LocalGenerationEvent.Partial(
                            text = chunk.text,
                            metrics = buildMetrics(
                                text = chunk.text,
                                duration = startedAt.elapsedNow(),
                                timeToFirstToken = firstTokenAt,
                                reportedOutputTokens = chunk.outputTokens,
                                reportedPromptTokens = reportedPromptTokens,
                            ),
                        ),
                    )
                }

                is GenerationChunk.Usage -> {
                    cpu = chunk.cpu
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
        emit(LocalGenerationEvent.Done(failure ?: outcomeFor(last, metrics.copy(cpu = cpu))))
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
}
