@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package org.apagar.shared.data.service

import io.github.aakira.napier.Napier
import kotlinx.coroutines.await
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
 * Reads a JS string into a Kotlin [String] through the Wasm JS interop adapter. A plain parameter
 * (not an extension receiver) is required because `js(...)` cannot be called on an extension, so the
 * parameter genuinely names the `js("...")` snippet's input.
 */
@Suppress("unused")
@OptIn(ExperimentalWasmJsInterop::class)
private fun jsStringToKotlin(value: JsString): String = js("value")

private fun toAvailability(status: String): EngineAvailability = when (status) {
    STATUS_AVAILABLE -> EngineAvailability.AVAILABLE
    STATUS_DOWNLOADABLE -> EngineAvailability.DOWNLOADABLE
    STATUS_DOWNLOADING -> EngineAvailability.DOWNLOADING
    else -> EngineAvailability.UNAVAILABLE
}

/**
 * Wasm/Web on-device engine backed by Chrome's Prompt API (Gemini Nano). Local-only: when the model
 * is not [EngineAvailability.AVAILABLE] a request is never made. `create()` is only called once the
 * model is available, so no user gesture (required for a first-time download) is needed here.
 */
class ChromePromptLlmEngine : LlmEngine {

    override suspend fun checkAvailability(): EngineAvailability = availabilityOf()

    @Suppress("TooGenericExceptionCaught")
    override suspend fun generate(prompt: String, tokenBudget: Int): LlmGenerationResult {
        if (availabilityOf() != EngineAvailability.AVAILABLE) {
            return LlmGenerationResult.ModelUnavailable
        }
        return runOnSession(prompt)
    }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun availabilityOf(): EngineAvailability =
        try {
            toAvailability(jsStringToKotlin(LanguageModel.availability().await()))
        } catch (e: Throwable) {
            Napier.w("LanguageModel.availability() falló", e)
            EngineAvailability.UNAVAILABLE
        }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun runOnSession(prompt: String): LlmGenerationResult {
        val session = try {
            LanguageModel.create().await()
        } catch (e: Throwable) {
            Napier.w("LanguageModel.create() falló", e)
            return LlmGenerationResult.Failed("No se pudo iniciar el modelo local")
        }
        return try {
            promptOn(session, prompt)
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
}
