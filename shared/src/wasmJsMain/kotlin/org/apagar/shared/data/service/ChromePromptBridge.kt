@file:Suppress("TooManyFunctions")
@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package org.apagar.shared.data.service

import kotlinx.coroutines.await
import org.apagar.shared.domain.service.ChatExchange
import kotlin.js.ExperimentalWasmJsInterop
import kotlin.js.JsAny
import kotlin.js.JsString
import kotlin.js.Promise
import kotlin.js.js

// Chrome can require additional assets for a language. Probe exactly the session we will open.
private fun sessionOptions(): JsAny = js("({ expectedOutputs: [{ type: 'text', languages: ['es'] }] })")

@Suppress("UnusedParameter")
internal fun nanoAvailability(options: JsAny = sessionOptions()): Promise<JsString> =
    js("LanguageModel.availability(options)")

/**
 * Reads a JS string into a Kotlin [String] through the Wasm JS interop adapter. In each function
 * below, parameters and return values are referenced only inside the `js("...")` snippet, which the
 * compiler cannot see, hence the suppression.
 */
@Suppress("UnusedParameter", "TooGenericExceptionCaught")
@OptIn(ExperimentalWasmJsInterop::class)
internal fun jsStringToKotlin(value: JsString): String = js("value")

internal fun isSecureContext(): Boolean = js("globalThis.isSecureContext === true")

/** True when the Prompt API global exists (Chrome 148+ desktop only). */
internal fun hasLanguageModel(): Boolean = js("typeof LanguageModel !== 'undefined'")

/** Major Chrome version from the user agent, or 0 when it cannot be parsed. */
internal fun chromeMajorVersion(): Int = js(
    "(() => { const m = (navigator.userAgent || '').match(/Chrome\\/(\\d+)/); " +
        "return m ? parseInt(m[1], 10) : 0; })()"
)

/**
 * Creates a session, declaring the output language. Chrome warns (and may reduce output quality)
 * when a request omits it: "No output language was specified in a LanguageModel API request."
 */
private external interface PendingSession : JsAny {
    val result: Promise<LanguageModelSession>
    fun abort()
}

@Suppress("UnusedParameter")
private fun startSession(options: JsAny): PendingSession = js(
    """(() => {
        const controller = new AbortController();
        const result = LanguageModel.create({ ...options, signal: controller.signal });
        return { result, abort() {
            controller.abort();
            result.then(session => session.destroy(), () => {});
        }};
    })()"""
)

@Suppress("UnusedParameter")
private fun addExchange(options: JsAny, question: String, answer: String): Unit = js(
    """(options.initialPrompts ??= []).push(
        {role: 'user', content: question}, {role: 'assistant', content: answer}
    )"""
)

internal suspend fun createSession(history: List<ChatExchange> = emptyList()): LanguageModelSession {
    val options = sessionOptions()
    history.forEach { addExchange(options, it.question, it.answer) }
    val pending = startSession(options)
    var acquired = false
    try {
        return pending.result.await().also { acquired = true }
    } finally {
        // A cancelled Kotlin await does not itself cancel Chrome's session creation.
        if (!acquired) pending.abort()
    }
}

/**
 * Starts `LanguageModel.create()` with a download-progress monitor that writes the fraction to
 * `globalThis.__apagarLlmProgress`. Called from a user gesture (button click), as Chrome requires
 * for a first-time model download. Returns a promise that resolves once the model is ready.
 */
@Suppress("UnusedParameter")
internal fun beginModelDownload(options: JsAny = sessionOptions()): Promise<JsAny?> = js(
    "(() => { globalThis.__apagarLlmProgress = 0; " +
        "return LanguageModel.create({ ...options, monitor(m) { " +
        "m.addEventListener('downloadprogress', (e) => { globalThis.__apagarLlmProgress = e.loaded; }); " +
        "} }).then((s) => { s.destroy(); globalThis.__apagarLlmProgress = 1; }); })()"
)

internal fun currentDownloadProgress(): Double = js("globalThis.__apagarLlmProgress || 0")

/**
 * Starts reading `session.promptStreaming(prompt)` and buffers each chunk in
 * `globalThis.__apagarLlmStream`. The stream is a `ReadableStream` that Wasm interop cannot await, so
 * the read loop stays in JavaScript and Kotlin drains the buffer with [shiftStreamChunk]. Buffering
 * (rather than calling back into Kotlin) keeps the drain cancellable and avoids reviving coroutines
 * from a JavaScript microtask.
 */
@Suppress("UnusedParameter")
internal fun startStreamPump(session: LanguageModelSession, prompt: String): Unit = js(
    "(() => { const state = { chunks: [], done: false, error: false }; " +
        "globalThis.__apagarLlmStream = state; " +
        "const reader = session.promptStreaming(prompt).getReader(); " +
        "const pump = () => reader.read().then(({ done, value }) => { " +
        "if (done) { state.done = true; return; } if (value) state.chunks.push(value); return pump(); }) " +
        ".catch(() => { state.error = true; state.done = true; }); " +
        "return pump(); })()"
)

/** Next buffered chunk, or an empty string when the buffer is drained. */
internal fun shiftStreamChunk(): String = js(
    "(() => { const state = globalThis.__apagarLlmStream; " +
        "if (!state || state.chunks.length === 0) return ''; return state.chunks.shift(); })()"
)

internal fun isStreamDone(): Boolean =
    js("!!(globalThis.__apagarLlmStream && globalThis.__apagarLlmStream.done)")

internal fun streamFailed(): Boolean = js("!!globalThis.__apagarLlmStream?.error")

internal fun clearStreamState(): Unit = js("delete globalThis.__apagarLlmStream")

@OptIn(ExperimentalWasmJsInterop::class)
internal external interface LanguageModelSession : JsAny {
    fun promptStreaming(input: String): JsAny
    fun destroy()
}
