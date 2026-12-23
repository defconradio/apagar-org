@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package org.apagar.shared.data.service

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull
import org.apagar.shared.domain.model.CpuSettings
import org.apagar.shared.domain.model.InferenceBackend
import kotlin.js.JsAny
import kotlin.js.js

internal external interface WorkerReply : JsAny {
    val done: Boolean
    val failed: Boolean
    val failure: String?
    val cached: Boolean
    val unsupported: Boolean
    val bufferMiB: Int?
    val progress: Double?
    val text: String?
    val input: Int?
    val output: Int?
    val threads: Int?
    val loadMs: Int?
    val firstMs: Int?
    val decodeRate: Double?
}

private external interface WorkerHandle : JsAny {
    fun terminate()
}

internal fun hasWebGpu(): Boolean = js("!!(globalThis.isSecureContext && navigator.gpu && globalThis.Worker)")

private fun availableThreads(): Int = js("navigator.hardwareConcurrency || 1")
private fun sharedMemory(): Boolean = js(
    "globalThis.crossOriginIsolated === true && typeof SharedArrayBuffer !== 'undefined' && typeof Atomics !== 'undefined'",
)

internal fun hasWasmCpu(): Boolean = js(
    "!!(globalThis.isSecureContext && globalThis.Worker && globalThis.WebAssembly && 'caches' in globalThis)",
)

@Suppress("UnusedParameter")
private fun createWorker(cpu: Boolean): WorkerHandle? = js(
    """(() => {
        try { return new Worker(cpu ? 'composeApp-cpu.js' : 'composeApp-webgpu.js'); }
        catch { return null; }
    })()""",
)

@Suppress("UnusedParameter")
private fun request(
    worker: WorkerHandle,
    command: String,
    modelId: String,
    prompt: String,
    threads: Int,
    reply: (WorkerReply) -> Unit,
): Unit = js(
    """(() => {
        worker.onmessage = ({data}) => reply(data);
        worker.onerror = worker.onmessageerror = () => reply({done: true, failed: true, failure: "worker"});
        const messages = command === "generate" ? [{role: "user", content: prompt}] : [];
        worker.postMessage({command, modelId, messages, threads});
    })()""",
)

/** A screen owns one runtime at a time. Termination cancels downloads and inference. */
internal class BrowserModelWorker {
    private val capabilities = CpuSettings(availableThreads(), sharedMemory(), 0)
    var settings = capabilities.copy(requested = WebModelSelection.threads().takeIf(capabilities::supports) ?: 0)
        private set
    private var singleThreadFallback = false

    fun setThreads(count: Int) {
        if (!settings.supports(count)) return
        close()
        singleThreadFallback = false
        settings = settings.copy(requested = count)
        WebModelSelection.saveThreads(count)
    }

    private var worker: WorkerHandle? = null
    private var backend: InferenceBackend? = null
    private var replies: Channel<WorkerReply>? = null

    suspend fun execute(
        command: String,
        model: BrowserModel,
        prompt: String = "",
        onFailure: (String?) -> Unit = {},
        onUpdate: suspend (WorkerReply) -> Unit = {},
    ): WorkerReply? {
        val threads = if (model.cpu && !singleThreadFallback) settings.threads else 1
        var failure: String? = null
        val result = runCommand(command, model, prompt, threads, { failure = it }, onUpdate)
        // ORT initializes its pool once. Retry a failed threaded startup in a fresh worker only.
        if (threads > 1 && failure == "threads") {
            singleThreadFallback = true
            return runCommand(command, model, prompt, 1, onFailure, onUpdate)
        }
        if (failure != null) onFailure(failure)
        return result
    }

    private suspend fun runCommand(
        command: String,
        model: BrowserModel,
        prompt: String,
        threads: Int,
        onFailure: (String?) -> Unit,
        onUpdate: suspend (WorkerReply) -> Unit,
    ): WorkerReply? {
        if (backend != model.backend) close()
        backend = model.backend
        val handle = worker ?: createWorker(backend == InferenceBackend.WASM_CPU)?.also { worker = it } ?: return null
        val channel = Channel<WorkerReply>(Channel.UNLIMITED)
        replies = channel
        var result: WorkerReply? = null
        try {
            request(handle, command, model.id, prompt, threads) { channel.trySend(it) }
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
