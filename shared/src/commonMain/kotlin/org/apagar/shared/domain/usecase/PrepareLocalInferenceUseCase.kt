package org.apagar.shared.domain.usecase

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import org.apagar.shared.domain.model.BackendPreference
import org.apagar.shared.domain.model.DeviceSupport
import org.apagar.shared.domain.model.DownloadOutcome
import org.apagar.shared.domain.model.InferenceBackend
import org.apagar.shared.domain.model.LlmGenerationResult
import org.apagar.shared.domain.model.LocalGenerationEvent
import org.apagar.shared.domain.model.LocalModelMenu
import org.apagar.shared.domain.model.TokenHeuristic
import org.apagar.shared.domain.service.ConversationContext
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
class PrepareLocalInferenceUseCase(
    private val engine: LlmEngine,
    private val runner: LocalGenerationRunner = LocalGenerationRunner(engine),
) {

    suspend fun support(): DeviceSupport = engine.support()

    suspend fun downloadModel(onProgress: (Float?) -> Unit): DownloadOutcome =
        engine.downloadModel(onProgress)

    /**
     * Removes the downloaded model, reclaiming the space it occupies.
     *
     * The model is hundreds of megabytes to a few gigabytes, so a user who no longer wants
     * on-device inference needs a way to give that space back.
     */
    suspend fun deleteModel(modelId: String, backend: InferenceBackend? = null): DownloadOutcome =
        if (backend == null) engine.deleteModel(modelId) else engine.deleteVariant(modelId, backend)

    /** The models the engine can offer the user, best first, and the one that is pinned. */
    suspend fun modelMenu(): LocalModelMenu = engine.modelMenu()

    /** Switches to [modelId] when the engine supports it. */
    suspend fun selectModel(modelId: String): Boolean = engine.selectModel(modelId)

    fun selectBackend(modelId: String, preference: BackendPreference): Boolean =
        engine.selectBackend(modelId, preference)

    fun setThinking(modelId: String, enabled: Boolean): Boolean = engine.setThinking(modelId, enabled)

    val cpuControl get() = engine.cpuControl

    val globalPrompt: String get() = engine.instructions?.prompt.orEmpty()
    val questionBudget: Int get() = DEFAULT_TOKEN_BUDGET - ConversationContext.reservedTokens(globalPrompt)

    fun saveGlobalPrompt(value: String): Boolean = engine.instructions?.save(value) == true

    /** A model can be installed on disk but fail to initialize in memory. */
    @Suppress("TooGenericExceptionCaught")
    suspend fun warmUp(): Boolean = try {
        engine.warmUp()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        false
    }

    fun resetConversation() = engine.resetConversation()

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
        val available = (tokenBudget - ConversationContext.reservedTokens(globalPrompt)).coerceAtLeast(0)
        when {
            trimmed.isEmpty() ->
                emit(LocalGenerationEvent.Done(LlmGenerationResult.Failed("Empty prompt")))

            estimateTokens(trimmed) > available -> {
                val estimated = estimateTokens(trimmed)
                emit(
                    LocalGenerationEvent.Done(
                        LlmGenerationResult.PromptTooLong(estimated, available),
                    ),
                )
            }

            else -> runner.run(trimmed, tokenBudget).collect { emit(it) }
        }
    }

    companion object {
        /** On-device requests are capped at 4000 tokens across Gemini Nano surfaces. */
        const val DEFAULT_TOKEN_BUDGET = 4_000

        /** Cheap upper-bound estimate: ~4 characters per token, rounded up. */
        fun estimateTokens(text: String): Int = TokenHeuristic.estimate(text)
    }
}
