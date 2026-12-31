package org.apagar.shared.domain.model

import kotlin.time.Duration

/**
 * Which on-device runtime can answer a request.
 *
 * A device may have more than one option: a phone with the AICore service runs Gemini Nano, while
 * a phone without it can still run a bundled open-weights model such as Gemma through LiteRT-LM.
 * The engine that ends up serving a request reports which one it was, so the UI can tell the user
 * what is actually running.
 */
enum class InferenceBackend {
    /** Gemini Nano, served by the platform's AICore system service through ML Kit. */
    GEMINI_NANO,

    /** Gemma, served in-process by LiteRT-LM. */
    GEMMA_LITERT,

    /** CPU-only llama.cpp JNI with GGUF weights on Android. */
    LLAMA_CPU,

    /** Qwen3 or Gemma in a WebLLM worker on the browser's local GPU. */
    WEBGPU,

    /** Quantized GGUF weights in a Wllama browser worker. */
    WASM_CPU,

    /** No on-device runtime is usable here. */
    NONE,
}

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
 *
 * [backend] names the runtime that is available, so the UI can say which model is answering.
 */
data class DeviceSupport(
    val availability: EngineAvailability,
    val summary: String,
    val canDownload: Boolean = false,
    val reason: InferenceUnavailableReason? = null,
    val backend: InferenceBackend = InferenceBackend.NONE,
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
                "Actualiza Google Play Services y la Play Store, o usa un modelo local que no " +
                "necesite ese servicio."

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
    data class Success(
        val text: String,
        val tokensUsed: Int? = null,
        val metrics: InferenceMetrics? = null,
    ) : LlmGenerationResult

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
 * Cheap character-to-token heuristic for platforms that do not report token counts.
 *
 * Roughly four characters per token holds across the Gemini family for Spanish and English
 * prose. It is an estimate and is labelled as such wherever it is shown, so it is never mistaken
 * for the platform's own accounting.
 */
object TokenHeuristic {
    /** Average characters per token used by the estimate. */
    const val CHARS_PER_TOKEN = 4

    /** Upper-bound estimate of the tokens in [text], rounded up. */
    fun estimate(text: String): Int =
        (text.length + CHARS_PER_TOKEN - 1) / CHARS_PER_TOKEN
}

/**
 * Measured cost of one on-device generation.
 *
 * [tokensPerSecond] is the throughput that matters to a user: it is how fast the model produces
 * text on *this* device. It is derived from [outputTokens] over the generation window, so it
 * reflects the real end-to-end speed rather than a benchmark.
 *
 * Durations are kept as [Duration] rather than whole milliseconds because a fast generation can
 * finish in under a millisecond; truncating to milliseconds would report zero and hide the
 * throughput entirely. [Duration] also carries sub-millisecond precision on every target, including
 * the browser, where the underlying clock has coarse resolution.
 *
 * Every field is nullable because platforms report different subsets: ML Kit reports authoritative
 * token counts from `UsageMetadata`, while the browser Prompt API reports none, so the browser
 * engine falls back to the [TokenHeuristic] estimate.
 */
data class InferenceMetrics(
    /** Tokens the model generated, as reported by the platform (or estimated). */
    val outputTokens: Int?,
    /** Tokens consumed by the prompt, as reported by the platform. */
    val promptTokens: Int? = null,
    /** Elapsed time of the generation. */
    val duration: Duration,
    /** Elapsed time until the first token was produced (time to first token). */
    val timeToFirstToken: Duration? = null,
    /**
     * True when [outputTokens] comes from the character heuristic rather than the platform. The UI
     * marks estimated figures with "≈" so they are not read as exact.
     */
    val tokensAreEstimated: Boolean = false,
    val cpu: CpuTiming? = null,
) {
    /** The generation window in whole milliseconds, for display. */
    val durationMs: Long get() = duration.inWholeMilliseconds

    /** The time to first token in whole milliseconds, for display. */
    val timeToFirstTokenMs: Long? get() = timeToFirstToken?.inWholeMilliseconds

    /**
     * Generation throughput in tokens per second, or null when the platform does not report token
     * counts or the duration is zero.
     */
    val tokensPerSecond: Float?
        get() {
            val tokens = outputTokens ?: return null
            if (tokens <= 0) return null
            val seconds = duration.inWholeNanoseconds / NANOS_PER_SECOND
            if (seconds <= 0.0) return null
            return tokens.toFloat() / seconds.toFloat()
        }

    /**
     * A compact, user-facing summary of the throughput, such as `"18.4 tok/s"`.
     *
     * Only the rate is shown. The token count and the millisecond timings are noise for the user —
     * what they want to know is how fast the model feels, and a figure they can compare at a glance.
     */
    fun describe(): String {
        val throughput = tokensPerSecond ?: return NO_THROUGHPUT
        val approximate = if (tokensAreEstimated) APPROXIMATION_MARK else ""
        return "$approximate${format(throughput)} tok/s"
    }

    fun cpuDetails(): String? = cpu?.let {
        val rate = it.decodeRate?.let { speed -> "${format(speed)} tok/s" } ?: NO_THROUGHPUT
        val load = it.loadMs?.let { ms -> "$ms ms" } ?: NO_THROUGHPUT
        val threads = if (it.threads == 1) "1 hilo" else "${it.threads} hilos"
        val prompt = if (it.encodeMs != null && it.prefillMs != null) {
            "Entrada: ${it.encodeMs} ms · Prefill: ${it.prefillMs} ms\n"
        } else ""
        "CPU · $threads · Carga: $load\n${prompt}Primer token: ${it.firstMs} ms · Total: $durationMs ms\n" +
            "Generación: $rate"
    }

    private fun format(value: Float): String {
        val rounded = (value * THROUGHPUT_DECIMALS).toInt() / THROUGHPUT_DECIMALS
        return if (rounded == rounded.toInt().toFloat()) {
            rounded.toInt().toString()
        } else {
            rounded.toString()
        }
    }

    private companion object {
        /** Marks a figure that was estimated rather than reported by the platform. */
        const val APPROXIMATION_MARK = "≈"

        /** Shown when there is no measurable throughput, for example a zero-length generation. */
        const val NO_THROUGHPUT = "—"

        /** Nanoseconds in one second, used to convert the duration into seconds. */
        const val NANOS_PER_SECOND = 1_000_000_000.0

        /** Decimal places kept when formatting a throughput figure. */
        const val THROUGHPUT_DECIMALS = 10f
    }
}

/**
 * Progress of one local generation: zero or more [Partial] snapshots followed by exactly one [Done].
 * [Partial.text] is the full response generated so far — render it as-is, no delta bookkeeping.
 */
sealed interface LocalGenerationEvent {

    /** [text] is everything the model has produced so far and replaces any previously rendered text. */
    data class Partial(
        val text: String,
        val metrics: InferenceMetrics? = null,
    ) : LocalGenerationEvent

    /** Terminal outcome of the request. Always the last event of the stream. */
    data class Done(val result: LlmGenerationResult) : LocalGenerationEvent
}

/** Outcome of a request to download the on-device model. */
sealed interface DownloadOutcome {
    data object Completed : DownloadOutcome
    data object NotAvailable : DownloadOutcome
    data class Failed(val message: String) : DownloadOutcome
}
