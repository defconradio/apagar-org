package org.apagar.shared.domain.service

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.map
import org.apagar.shared.domain.model.BackendPreference
import org.apagar.shared.domain.model.CpuSettings
import org.apagar.shared.domain.model.CpuTiming
import org.apagar.shared.domain.model.DeviceSupport
import org.apagar.shared.domain.model.DownloadOutcome
import org.apagar.shared.domain.model.InferenceBackend
import org.apagar.shared.domain.model.LocalModelMenu

/**
 * A generation emits cumulative text, final token accounting or a user-safe failure.
 */
sealed interface GenerationChunk {

    /** Cumulative text and, when available, the generated token count excluding the prompt. */
    data class Text(val text: String, val outputTokens: Int? = null) : GenerationChunk

    data class Failure(val message: String) : GenerationChunk

    /**
     * The platform's token accounting for the completed generation. [outputTokens] and
     * [promptTokens] are null when the platform does not report them.
     */
    data class Usage(
        val outputTokens: Int?,
        val promptTokens: Int?,
        val cpu: CpuTiming? = null,
    ) : GenerationChunk
}

/**
 * Port for on-device (local-only) LLM inference. Implementations live in platform source sets and must
 * never perform a network call for inference: when the on-device model is absent, [generateStream]
 * emits nothing and the caller reports the model as unavailable rather than falling back to a remote
 * model.
 */
@Suppress("TooManyFunctions")
interface LlmEngine {

    /**
     * The runtime this engine serves. [InferenceBackend.NONE] means the engine cannot run at all
     * here, which is the default for engines that have not opted in.
     */
    val backend: InferenceBackend
        get() = InferenceBackend.NONE

    /** Reports whether the on-device model can run here, with a user-facing explanation. */
    suspend fun support(): DeviceSupport

    /**
     * Triggers the model download where supported. [onProgress] receives a 0..1 fraction when the
     * platform reports bytes, or null to signal an indeterminate download.
     */
    suspend fun downloadModel(onProgress: (Float?) -> Unit): DownloadOutcome

    /**
     * Removes the downloaded model from storage, reclaiming the space it occupies.
     *
     * The model is hundreds of megabytes to a few gigabytes, so a user who no longer wants
     * on-device inference needs a way to give that space back. Default is a no-op for engines that
     * download nothing.
     */
    suspend fun deleteModel(modelId: String): DownloadOutcome = DownloadOutcome.NotAvailable

    /** Available only for engines with independent CPU and GPU variants. */
    val backendControl: BackendControl? get() = null
    val modelDownloads: ModelDownloads? get() = null

    /**
     * The models this engine can offer the user, together with the one that will answer.
     *
     * Engines that serve a single platform-provided model still return one entry, so the chooser can
     * show it — and, when the platform cannot run it, explain why rather than leaving the user
     * wondering whether the app is broken.
     */
    suspend fun modelMenu(): LocalModelMenu = LocalModelMenu()

    /**
     * Switches to [modelId], which must be one of [modelMenu]'s choices.
     *
     * Switching does not download anything: the newly chosen model becomes the one that
     * [downloadModel] fetches, and the previously chosen one stays on disk until it is deleted.
     *
     * Returns false when the engine does not know [modelId] or cannot run it here.
     */
    suspend fun selectModel(modelId: String): Boolean = false

    /** Set reasoning for the next turn without reloading the model or resetting the chat. */
    val thinkingControl: ThinkingControl? get() = null

    val cpuControl: CpuControl? get() = null
    val instructions: LocalInstructions? get() = null
    val conversationContext: ConversationContext? get() = null

    /**
     * Runs [prompt] on the on-device model, emitting **cumulative** snapshots of the generated text as
     * they arrive: every emission is the full response produced so far, so a renderer can replace its
     * output without tracking deltas.
     *
     * Emits nothing when the model is not available, and emits a single blank snapshot when the model
     * responded without producing text. [tokenBudget] is the maximum number of prompt tokens the caller
     * is willing to spend; implementations that can enforce it should.
     *
     * Streaming matters for perceived latency: waiting for the complete response before rendering
     * leaves the screen empty for seconds.
     */
    fun generateStream(prompt: String, tokenBudget: Int): Flow<String>

    /**
     * Runs [prompt] on the on-device model, additionally reporting the token counts the platform
     * knows about.
     *
     * The default implementation delegates to [generateStream] and reports no token counts, so
     * engines that cannot measure keep working unchanged. Engines that can — ML Kit exposes
     * `UsageMetadata` — override this to surface the real numbers, which is what makes a
     * tokens-per-second figure trustworthy rather than an estimate.
     */
    fun generateStreamWithUsage(prompt: String, tokenBudget: Int): Flow<GenerationChunk> =
        generateStream(prompt, tokenBudget).map { GenerationChunk.Text(it) }

    /** True only when ready for input. Engines without a separate load step are ready immediately. */
    suspend fun warmUp(): Boolean = true

    /** Discard chat history without shutting down the model itself. */
    fun resetConversation() = Unit

    /**
     * Releases platform resources held for inference (AICore client, pre-warmed browser session).
     * Default is a no-op for engines that hold none.
     */
    fun close() = Unit

    /**
     * Releases the resources [close] discards, suspending until teardown is done so a router can
     * wait for the old model to leave memory before switching to another engine.
     */
    suspend fun releaseForSwitch() = close()
}

/** Engines with structured output derive the plain text stream from the same source. */
interface UsageReportingEngine : LlmEngine {
    override fun generateStreamWithUsage(prompt: String, tokenBudget: Int): Flow<GenerationChunk>

    override fun generateStream(prompt: String, tokenBudget: Int): Flow<String> =
        generateStreamWithUsage(prompt, tokenBudget)
            .filterIsInstance<GenerationChunk.Text>()
            .map { it.text }
}

/** Runtimes with chat templates must receive roles, not a transcript inside a user message. */
interface TurnBasedEngine : UsageReportingEngine {
    fun generateTurn(turn: ChatTurn): Flow<GenerationChunk>

    override fun generateStreamWithUsage(prompt: String, tokenBudget: Int): Flow<GenerationChunk> =
        generateTurn(ChatTurn(prompt))
}

interface BackendControl {
    fun select(modelId: String, preference: BackendPreference): Boolean
    suspend fun delete(modelId: String, backend: InferenceBackend): DownloadOutcome
}

fun interface ThinkingControl {
    fun setThinking(modelId: String, enabled: Boolean): Boolean
}

fun interface CpuControl {
    fun configure(settings: CpuSettings)
}

/** Keep edits active for this session even when persistent storage is unavailable. */
class LocalInstructions(initial: String = "", private val persist: (String) -> Boolean = { false }) {
    var prompt: String = initial
        private set

    fun save(value: String): Boolean {
        prompt = value.trim()
        return persist(prompt)
    }
}
