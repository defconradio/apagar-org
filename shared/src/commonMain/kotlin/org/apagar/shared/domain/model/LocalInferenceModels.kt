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
 * Why the on-device model cannot run on this device, in platform-neutral terms.
 *
 * Platform engines map their own failure signals onto these reasons (Android: ML Kit
 * `GenAiException.ErrorCode`; Chrome: the Prompt API availability string), so the UI can explain
 * the real cause instead of a generic "not detected".
 */
enum class InferenceUnavailableReason {
    /** The platform's inference runtime is not installed or too old on this device. */
    RUNTIME_MISSING,

    /** The device model is not part of the platform's supported hardware matrix. */
    DEVICE_UNSUPPORTED,

    /** The OS version is too old for the on-device model. */
    OS_VERSION_UNSUPPORTED,

    /** The service is present but temporarily failing; a retry may succeed. */
    TEMPORARY_ERROR,

    /** A usage quota for this app or device was exhausted. */
    QUOTA_EXCEEDED,

    /** The request was made while the app was in the background. */
    BACKGROUND_BLOCKED,

    /** The device is short on storage for the model. */
    NOT_ENOUGH_DISK_SPACE,

    /** The platform reported a failure this app cannot classify any further. */
    UNKNOWN,
}

/**
 * Whether the on-device model can run here, plus a user-facing [summary] explaining the state.
 * [canDownload] is true only when triggering a model download is meaningful (i.e. the runtime
 * supports it and the model is merely missing).
 *
 * [reason] carries the machine-readable cause when the model is [EngineAvailability.UNAVAILABLE],
 * so callers can react to a missing runtime differently from an unsupported device.
 */
data class DeviceSupport(
    val availability: EngineAvailability,
    val summary: String,
    val canDownload: Boolean = false,
    val reason: InferenceUnavailableReason? = null,
)

/**
 * Explains why the on-device model is unavailable, in the user's language.
 *
 * The platform engines report failures through their own codes (Android: ML Kit's
 * `GenAiException.ErrorCode`; Chrome: the Prompt API availability string). Mapping those onto a
 * single vocabulary here keeps the user-facing text in one place and lets the reason be asserted
 * in unit tests without an Android device.
 */
object InferenceUnavailableExplainer {

    /**
     * Builds the user-facing explanation for [reason]. Every branch names a concrete action or
     * condition, so the user learns what to change rather than that "something" is missing.
     */
    fun explain(reason: InferenceUnavailableReason): String = when (reason) {
        InferenceUnavailableReason.RUNTIME_MISSING ->
            "Este dispositivo no tiene el servicio AICore, que es donde se ejecuta Gemini Nano. " +
                "Actualiza Google Play Services y la Play Store, o prueba en un dispositivo " +
                "compatible con Gemini Nano."

        InferenceUnavailableReason.DEVICE_UNSUPPORTED ->
            "Este dispositivo no admite Gemini Nano. $SUPPORTED_DEVICES"

        InferenceUnavailableReason.OS_VERSION_UNSUPPORTED ->
            "Tu versión de Android es demasiado antigua para Gemini Nano. $SUPPORTED_DEVICES"

        InferenceUnavailableReason.TEMPORARY_ERROR ->
            "El servicio de IA del dispositivo falló temporalmente. Inténtalo de nuevo en un momento."

        InferenceUnavailableReason.QUOTA_EXCEEDED ->
            "Se alcanzó la cuota de uso de IA en este dispositivo. Inténtalo más tarde."

        InferenceUnavailableReason.BACKGROUND_BLOCKED ->
            "La IA en el dispositivo solo funciona con la app en primer plano."

        InferenceUnavailableReason.NOT_ENOUGH_DISK_SPACE ->
            "No hay espacio suficiente en el dispositivo para descargar el modelo local."

        InferenceUnavailableReason.UNKNOWN ->
            "No se pudo consultar el motor de IA del dispositivo."
    }

    /**
     * Google's supported-device matrix for the Prompt API, as published for Gemini Nano 3 and 4.
     * Kept coarse on purpose: it names the families a user is likely to recognise instead of an
     * exhaustive SKU list that goes stale with every release.
     */
    const val SUPPORTED_DEVICES =
        "Requiere un dispositivo compatible con Gemini Nano (por ejemplo Pixel 9/10/11, " +
            "Galaxy S25/S26 o modelos recientes de OnePlus, OPPO, vivo, Xiaomi, Honor, " +
            "Motorola, realme, Sony y POCO)."
}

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
