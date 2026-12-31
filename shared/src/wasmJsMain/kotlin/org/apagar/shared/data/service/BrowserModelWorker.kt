@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package org.apagar.shared.data.service

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull
import org.apagar.shared.domain.model.CpuSettings
import org.apagar.shared.domain.model.InferenceBackend
import org.apagar.shared.domain.service.ChatTurn
import kotlin.js.JsAny
import kotlin.js.js

internal external interface WorkerReply : JsAny {
    val done: Boolean
    val failed: Boolean
    val failure: String?
    val cached: Boolean
    val legacy: Boolean
    val unsupported: Boolean
    val bufferMiB: Int?
    val progress: Double?
    val text: String?
    val delta: String?
    val input: Int?
    val output: Int?
    val threads: Int?
    val loadMs: Int?
    val firstMs: Int?
    val encodeMs: Int?
    val prefillMs: Int?
    val decodeRate: Double?
}

private external interface WorkerHandle : JsAny {
    fun terminate()
}

internal fun hasWebGpu(): Boolean = js("!!(globalThis.isSecureContext && navigator.gpu && globalThis.Worker)")

private fun availableThreads(): Int = js("navigator.hardwareConcurrency || 1")
private fun lowMemory(): Boolean = js("navigator.deviceMemory > 0 && navigator.deviceMemory <= 4")
private fun sharedMemory(): Boolean = js(
    "!!(globalThis.crossOriginIsolated && globalThis.SharedArrayBuffer && globalThis.Atomics)",
)

internal fun hasWasmCpu(): Boolean = js(
    "!!(globalThis.isSecureContext && globalThis.Worker && globalThis.WebAssembly && navigator.storage?.getDirectory)",
)

@Suppress("UnusedParameter")
private fun createWorker(cpu: Boolean): WorkerHandle? = js(
    """(() => {
        try { return new Worker(cpu ? 'composeApp-cpu.js' : 'composeApp-webgpu.js'); }
        catch { return null; }
    })()""",
)

@Suppress("UnusedParameter")
private fun payload(command: String, modelId: String, threads: Int, thinking: Boolean): JsAny = js(
    "({command, modelId, threads, thinking, messages: []})",
)

@Suppress("UnusedParameter")
private fun addMessage(data: JsAny, role: String, content: String): Unit =
    js("data.messages.push({role, content})")

@Suppress("UnusedParameter")
private fun request(worker: WorkerHandle, data: JsAny, reply: (WorkerReply) -> Unit): Unit = js(
    """(() => {
        // Wasm numeric interop coerces undefined to zero, e.g. a missing GPU limit becomes 0 MiB.
        worker.onmessage = ({data}) => reply({
            legacy: false, bufferMiB: null, progress: null, output: null, input: null, threads: null,
            loadMs: null, firstMs: null, encodeMs: null, prefillMs: null, decodeRate: null,
            text: null, delta: null, failure: null, ...data
        });
        worker.onerror = worker.onmessageerror = () => reply({done: true, failed: true, failure: "worker"});
        worker.postMessage(data);
    })()""",
)

/** A screen owns one runtime at a time. Termination cancels downloads and inference. */
internal class BrowserModelWorker {
    private val capabilities = CpuSettings(availableThreads(), sharedMemory(), 0)
    private var requested = WebModelSelection.threads().takeIf(capabilities::supports) ?: 0
    private val thinking = mutableMapOf<String, Boolean>()
    private val singleThreadFallback = mutableSetOf<String>()

    fun settingsFor(model: BrowserModel): CpuSettings {
        val measured = WebModelSelection.tunedThreads(model.id, capabilities.available)
        val automatic = when {
            !capabilities.sharedMemory || model.id in singleThreadFallback -> 1
            measured != null && measured > 0 && capabilities.supports(measured) -> measured
            lowMemory() -> minOf(2, capabilities.automatic)
            else -> capabilities.automatic
        }
        return capabilities.copy(requested = requested, automatic = automatic)
    }

    fun thinkingFor(model: BrowserModel): Boolean? {
        val default = model.cpuThinkingDefault?.takeIf { model.cpu } ?: return null
        return thinking.getOrPut(model.id) { WebModelSelection.thinking(model.id) ?: default }
    }

    fun setThinking(model: BrowserModel, enabled: Boolean): Boolean {
        if (thinkingFor(model) == null) return false
        thinking[model.id] = enabled
        WebModelSelection.saveThinking(model.id, enabled)
        return true
    }

    fun configure(model: BrowserModel, settings: CpuSettings) {
        val count = settings.requested
        if (!model.cpu || !capabilities.supports(count)) return
        if (requested == count) return
        close()
        singleThreadFallback.clear()
        requested = count
        WebModelSelection.saveThreads(count)
    }

    private var worker: WorkerHandle? = null
    private var backend: InferenceBackend? = null
    private var replies: Channel<WorkerReply>? = null

    suspend fun execute(
        command: String,
        model: BrowserModel,
        turn: ChatTurn? = null,
        onFailure: (String?) -> Unit = {},
        onUpdate: suspend (WorkerReply) -> Unit = {},
    ): WorkerReply? {
        val settings = if (model.cpu) settingsFor(model) else null
        val threads = if (model.id in singleThreadFallback) 1 else settings?.threads ?: 1
        var failure: String? = null
        fun message(count: Int) = payload(command, model.id, count, thinkingFor(model) == true).also { data ->
            turn?.history?.forEach {
                addMessage(data, "user", it.question)
                addMessage(data, "assistant", it.answer)
            }
            if (turn != null) addMessage(data, "user", turn.currentPrompt)
        }
        val result = runCommand(model.backend, message(threads), { failure = it }, onUpdate)
        // Retry a failed threaded startup in a fresh worker only.
        if (threads > 1 && failure == "threads") {
            singleThreadFallback.add(model.id)
            return runCommand(model.backend, message(1), onFailure, onUpdate)
        }
        if (failure != null) onFailure(failure)
        return result
    }

    suspend fun fileCommand(
        command: String,
        id: String,
        runtime: InferenceBackend,
        onFailure: (String?) -> Unit = {},
        onUpdate: suspend (WorkerReply) -> Unit = {},
    ): WorkerReply? = runCommand(runtime, payload(command, id, 1, false), onFailure, onUpdate)

    private suspend fun runCommand(
        runtime: InferenceBackend,
        data: JsAny,
        onFailure: (String?) -> Unit,
        onUpdate: suspend (WorkerReply) -> Unit,
    ): WorkerReply? {
        if (backend != runtime) close()
        backend = runtime
        val handle = worker ?: createWorker(runtime == InferenceBackend.WASM_CPU)?.also { worker = it } ?: return null
        val channel = Channel<WorkerReply>(Channel.UNLIMITED)
        replies = channel
        var result: WorkerReply? = null
        try {
            request(handle, data) { channel.trySend(it) }
            var reply = channel.nextReply()
            while (reply != null && !reply.done) {
                onUpdate(reply)
                reply = channel.nextReply()
            }
            result = reply?.takeUnless { it.failed }
            if (result == null && replies === channel) {
                onFailure(if (reply == null) "timeout" else reply.failure)
            }
        } finally {
            channel.close()
            if (replies === channel) {
                replies = null
                if (result == null) close()
            }
        }
        return result
    }

    private suspend fun Channel<WorkerReply>.nextReply(): WorkerReply? =
        withTimeoutOrNull(IDLE_TIMEOUT_MS) { receiveCatching().getOrNull() }

    fun close() {
        replies?.close()
        replies = null
        worker?.terminate()
        worker = null
    }

    private companion object {
        const val IDLE_TIMEOUT_MS = 180_000L
    }
}
