@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package org.apagar.shared.data.service

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull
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
}

private external interface WorkerHandle : JsAny {
    fun terminate()
}

internal fun hasWebGpu(): Boolean = js("!!(globalThis.isSecureContext && navigator.gpu && globalThis.Worker)")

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
    reply: (WorkerReply) -> Unit,
): Unit = js(
    """(() => {
        worker.onmessage = ({data}) => reply(data);
        worker.onerror = worker.onmessageerror = () => reply({done: true, failed: true, failure: "worker"});
        const messages = command === "generate" ? [{role: "user", content: prompt}] : [];
        worker.postMessage({command, modelId, messages});
    })()""",
)

/** A screen owns one runtime at a time. Termination cancels downloads and inference. */
internal class BrowserModelWorker {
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
        if (backend != model.backend) close()
        backend = model.backend
        val handle = worker ?: createWorker(backend == InferenceBackend.WASM_CPU)?.also { worker = it } ?: return null
        val channel = Channel<WorkerReply>(Channel.UNLIMITED)
        replies = channel
        var result: WorkerReply? = null
        try {
            request(handle, command, model.id, prompt) { channel.trySend(it) }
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
