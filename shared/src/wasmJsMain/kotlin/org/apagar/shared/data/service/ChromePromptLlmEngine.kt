@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package org.apagar.shared.data.service

import io.github.aakira.napier.Napier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.await
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.apagar.shared.domain.model.DeviceSupport
import org.apagar.shared.domain.model.DownloadOutcome
import org.apagar.shared.domain.model.EngineAvailability
import org.apagar.shared.domain.model.LlmGenerationResult
import org.apagar.shared.domain.service.LlmEngine
import kotlin.js.ExperimentalWasmJsInterop
import kotlin.js.JsAny
import kotlin.js.JsString
import kotlin.js.Promise
import kotlin.js.js

private const val STATUS_AVAILABLE = "available"
private const val STATUS_DOWNLOADABLE = "downloadable"
private const val STATUS_DOWNLOADING = "downloading"
private const val MIN_CHROME_VERSION = 148
private const val POLL_INTERVAL_MS = 200L

/**
 * Chrome's built-in Prompt API surface (the `LanguageModel` global). In Kotlin/Wasm, `external`
 * declarations map to the JavaScript global scope by default, so no `@JsGlobal` is needed. Wasm
 * interop requires `Promise` type arguments to be `JsAny` subtypes, hence [JsString] rather than
 * Kotlin `String`. See
 * https://developer.chrome.com/docs/modern-web-guidance/guides/built-in-ai/language-model
 */
@OptIn(ExperimentalWasmJsInterop::class)
private external interface LanguageModelSession : JsAny {
    fun prompt(input: String): Promise<JsString>
    fun destroy()
}

@OptIn(ExperimentalWasmJsInterop::class)
private external object LanguageModel : JsAny {
    fun availability(): Promise<JsString>
    fun create(): Promise<LanguageModelSession>
}

/**
 * Reads a JS string into a Kotlin [String] through the Wasm JS interop adapter. The parameter is
 * referenced by the `js("value")` snippet even though the compiler cannot see that use.
 */
@Suppress("UnusedParameter")
@OptIn(ExperimentalWasmJsInterop::class)
private fun jsStringToKotlin(value: JsString): String = js("value")

/** True when the Prompt API global exists (Chrome 148+ desktop only). */
private fun hasLanguageModel(): Boolean = js("typeof LanguageModel !== 'undefined'")

/** Major Chrome version from the user agent, or 0 when it cannot be parsed. */
private fun chromeMajorVersion(): Int = js(
    "(() => { const m = (navigator.userAgent || '').match(/Chrome\\/(\\d+)/); " +
        "return m ? parseInt(m[1], 10) : 0; })()"
)

/**
 * Starts `LanguageModel.create()` with a download-progress monitor that writes the fraction to
 * `globalThis.__apagarLlmProgress`. Called from a user gesture (button click), as Chrome requires
 * for a first-time model download. Returns a promise that resolves once the model is ready.
 */
private fun beginModelDownload(): Promise<JsAny?> = js(
    "(() => { globalThis.__apagarLlmProgress = 0; " +
        "return LanguageModel.create({ monitor(m) { " +
        "m.addEventListener('downloadprogress', (e) => { globalThis.__apagarLlmProgress = e.loaded; }); " +
        "} }).then((s) => { s.destroy(); globalThis.__apagarLlmProgress = 1; }); })()"
)

private fun currentDownloadProgress(): Double = js("globalThis.__apagarLlmProgress || 0")

private fun toAvailability(status: String): EngineAvailability = when (status) {
    STATUS_AVAILABLE -> EngineAvailability.AVAILABLE
    STATUS_DOWNLOADABLE -> EngineAvailability.DOWNLOADABLE
    STATUS_DOWNLOADING -> EngineAvailability.DOWNLOADING
    else -> EngineAvailability.UNAVAILABLE
}

/**
 * Wasm/Web on-device engine backed by Chrome's Prompt API (Gemini Nano). Local-only: when the model
 * is not [EngineAvailability.AVAILABLE] a request is never made. Downloads are only triggered from
 * an explicit user gesture.
 */
class ChromePromptLlmEngine : LlmEngine {

    override suspend fun support(): DeviceSupport = when {
        !hasLanguageModel() -> unsupportedBrowser()
        chromeMajorVersion() in 1 until MIN_CHROME_VERSION -> outdatedChrome()
        else -> availabilitySupport()
    }

    override suspend fun downloadModel(onProgress: (Float?) -> Unit): DownloadOutcome =
        coroutineScope {
            val availability = support().availability
            if (availability != EngineAvailability.DOWNLOADABLE &&
                availability != EngineAvailability.DOWNLOADING
            ) {
                return@coroutineScope DownloadOutcome.NotAvailable
            }
            downloadAndWait(onProgress)
        }

    override suspend fun generate(prompt: String, tokenBudget: Int): LlmGenerationResult {
        if (support().availability != EngineAvailability.AVAILABLE) {
            return LlmGenerationResult.ModelUnavailable
        }
        return withSession { promptOn(it, prompt) }
    }

    private fun unsupportedBrowser(): DeviceSupport = DeviceSupport(
        availability = EngineAvailability.UNAVAILABLE,
        summary = "Tu navegador no expone la Prompt API (LanguageModel). Usa Chrome " +
            "$MIN_CHROME_VERSION+ de escritorio (Windows, macOS, Linux o Chromebook Plus) " +
            "con 16 GB de RAM y 22 GB libres.",
    )

    private fun outdatedChrome(): DeviceSupport = DeviceSupport(
        availability = EngineAvailability.UNAVAILABLE,
        summary = "Tu Chrome es anterior a la versión $MIN_CHROME_VERSION. " +
            "Actualiza Chrome de escritorio para usar Gemini Nano.",
    )

    @Suppress("TooGenericExceptionCaught")
    private suspend fun availabilitySupport(): DeviceSupport =
        try {
            val availability = toAvailability(jsStringToKotlin(LanguageModel.availability().await()))
            DeviceSupport(
                availability = availability,
                summary = summaryFor(availability),
                canDownload = availability == EngineAvailability.DOWNLOADABLE,
            )
        } catch (e: Throwable) {
            Napier.w("LanguageModel.availability() falló", e)
            DeviceSupport(
                availability = EngineAvailability.UNAVAILABLE,
                summary = "La Prompt API respondió con un error. Comprueba que usas Chrome " +
                    "$MIN_CHROME_VERSION+ de escritorio con 16 GB de RAM.",
            )
        }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun CoroutineScope.downloadAndWait(onProgress: (Float?) -> Unit): DownloadOutcome =
        try {
            val monitor = launch {
                while (true) {
                    onProgress(currentDownloadProgress().toFloat())
                    delay(POLL_INTERVAL_MS)
                }
            }
            beginModelDownload().await()
            monitor.cancel()
            onProgress(1f)
            DownloadOutcome.Completed
        } catch (e: Throwable) {
            Napier.w("Descarga del modelo local falló", e)
            DownloadOutcome.Failed(e.message ?: "Falló la descarga del modelo local")
        }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun withSession(
        block: suspend (LanguageModelSession) -> LlmGenerationResult,
    ): LlmGenerationResult {
        val session = try {
            LanguageModel.create().await()
        } catch (e: Throwable) {
            Napier.w("LanguageModel.create() falló", e)
            return LlmGenerationResult.Failed("No se pudo iniciar el modelo local")
        }
        return try {
            block(session)
        } finally {
            session.destroy()
        }
    }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun promptOn(
        session: LanguageModelSession,
        prompt: String,
    ): LlmGenerationResult {
        val text = try {
            jsStringToKotlin(session.prompt(prompt).await())
        } catch (e: Throwable) {
            Napier.w("session.prompt() falló", e)
            return LlmGenerationResult.Failed("Falló la inferencia en el dispositivo")
        }
        return if (text.isBlank()) LlmGenerationResult.Failed("El modelo devolvió una respuesta vacía")
        else LlmGenerationResult.Success(text)
    }

    private fun summaryFor(availability: EngineAvailability): String = when (availability) {
        EngineAvailability.AVAILABLE ->
            "Modelo Gemini Nano disponible en el navegador."
        EngineAvailability.DOWNLOADABLE ->
            "El modelo Gemini Nano aún no está descargado. Pulsa el botón para descargarlo " +
                "(requiere un gesto del usuario)."
        EngineAvailability.DOWNLOADING ->
            "El modelo Gemini Nano se está descargando."
        EngineAvailability.UNAVAILABLE ->
            "Este equipo no puede ejecutar Gemini Nano (revisa RAM, núcleos de CPU y espacio libre)."
    }
}
