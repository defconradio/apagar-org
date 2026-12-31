@file:Suppress("TooManyFunctions")
@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package org.apagar.shared.data.service

import kotlinx.coroutines.await
import kotlinx.coroutines.withTimeoutOrNull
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
internal external interface LanguageModelSession : JsAny {
    val ready: Promise<JsAny?>
    val progress: Double
    fun start(prompt: String)
    fun shift(): String
    val done: Boolean
    val failed: Boolean
    fun destroy()
}

// Keep the reader and queue local to the session. A stopped turn can still receive a late read.
@Suppress("UnusedParameter")
private fun startSession(options: JsAny, download: Boolean): LanguageModelSession = js(
    """(() => {
        const controller = new AbortController();
        const { signal } = controller;
        const chunks = [];
        let session, reader, progress = 0, done = false, failed = false;
        if (download) options.monitor = m => m.addEventListener('downloadprogress', e => { progress = e.loaded; });
        const ready = LanguageModel.create({ ...options, signal }).then(model => {
            if (signal.aborted) model.destroy();
            else session = model;
        });
        return {
            ready,
            get progress() { return progress; },
            get done() { return done; },
            get failed() { return failed; },
            shift() { return chunks.shift() || ''; },
            start(prompt) {
                reader = session.promptStreaming(prompt, { signal }).getReader();
                const pump = () => reader.read().then(result => {
                    if (signal.aborted) return;
                    if (result.done) { done = true; return; }
                    if (result.value) chunks.push(result.value);
                    return pump();
                });
                pump().catch(() => { failed = true; done = true; });
            },
            destroy() {
                if (signal.aborted) return;
                if (reader && !done) reader.cancel().catch(() => {});
                controller.abort();
                session?.destroy();
                reader = session = null;
                chunks.length = 0;
            }
        };
    })()"""
)

@Suppress("UnusedParameter")
private fun addExchange(options: JsAny, question: String, answer: String): Unit = js(
    """(options.initialPrompts ??= []).push(
        {role: 'user', content: question}, {role: 'assistant', content: answer}
    )"""
)

private const val SESSION_TIMEOUT_MS = 90_000L

internal suspend fun createSession(history: List<ChatExchange> = emptyList()): LanguageModelSession {
    val options = sessionOptions()
    history.forEach { addExchange(options, it.question, it.answer) }
    val session = startSession(options, download = false)
    var acquired = false
    try {
        acquired = withTimeoutOrNull(SESSION_TIMEOUT_MS) {
            session.ready.await()
            true
        } == true
        check(acquired) { "Gemini Nano session timed out" }
        return session
    } finally {
        if (!acquired) session.destroy()
    }
}

/** Explicit download only. Do not impose the warm-up timeout on a multi-GB transfer. */
internal fun beginModelDownload(): LanguageModelSession = startSession(sessionOptions(), download = true)
