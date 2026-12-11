package org.apagar.shared.domain.model

/**
 * Availability of the on-device model, mirroring platform statuses (AICore `FeatureStatus` on
 * Android / `LanguageModel.availability()` on Chrome).
 */
enum class EngineAvailability {
    AVAILABLE,
    DOWNLOADABLE,
    DOWNLOADING,
    UNAVAILABLE,
}

/**
 * Whether the on-device model can run here, plus a user-facing [summary] explaining the state.
 * [canDownload] is true only when triggering a model download is meaningful (i.e. the runtime
 * supports it and the model is merely missing).
 */
data class DeviceSupport(
    val availability: EngineAvailability,
    val summary: String,
    val canDownload: Boolean = false,
)

/**
 * Outcome of a local inference request. This type never represents a cloud response: the app is
 * local-only, so an unavailable model or an over-budget prompt is returned as data.
 */
sealed interface LlmGenerationResult {

    /** The on-device model produced [text]. [tokensUsed] is null when the platform does not report it. */
    data class Success(val text: String, val tokensUsed: Int? = null) : LlmGenerationResult

    /** No on-device model is present on this device; the caller must inform the user. */
    data object ModelUnavailable : LlmGenerationResult

    /**
     * The prompt exceeds the on-device token budget. There is no cloud fallback, so the caller asks
     * the user to reduce the problem.
     */
    data class PromptTooLong(val estimatedTokens: Int, val budget: Int) : LlmGenerationResult

    /** The engine was available but inference failed. */
    data class Failed(val message: String) : LlmGenerationResult
}

/**
 * Progress of one local generation: zero or more [Partial] snapshots followed by exactly one [Done].
 * [Partial.text] is the full response generated so far — render it as-is, no delta bookkeeping.
 */
sealed interface LocalGenerationEvent {

    /** [text] is everything the model has produced so far and replaces any previously rendered text. */
    data class Partial(val text: String) : LocalGenerationEvent

    /** Terminal outcome of the request. Always the last event of the stream. */
    data class Done(val result: LlmGenerationResult) : LocalGenerationEvent
}

/** Outcome of a request to download the on-device model. */
sealed interface DownloadOutcome {
    data object Completed : DownloadOutcome
    data object NotAvailable : DownloadOutcome
    data class Failed(val message: String) : DownloadOutcome
}
