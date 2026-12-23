@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package org.apagar.shared.data.service

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.js.JsAny
import kotlin.js.js

internal external interface WorkerReply : JsAny {
    val done: Boolean
    val failed: Boolean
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

private fun createWorker(): WorkerHandle? = js(
    "(() => { try { return new Worker('composeApp-webgpu.js'); } catch { return null; } })()",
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
        worker.onerror = worker.onmessageerror = () => reply({done: true, failed: true});
        worker.postMessage({command, modelId, prompt});
    })()""",
)

/** A worker belongs to one screen. Termination also stops in-flight downloads and GPU inference. */
internal class WebGpuWorker {
    private var worker: WorkerHandle? = null
    private var replies: Channel<WorkerReply>? = null

    suspend fun execute(
        command: String,
        modelId: String,
        prompt: String = "",
        onUpdate: suspend (WorkerReply) -> Unit = {},
    ): WorkerReply? {
        val handle = worker ?: createWorker()?.also { worker = it } ?: return null
        val channel = Channel<WorkerReply>(Channel.UNLIMITED)
        replies = channel
        var result: WorkerReply? = null
        try {
            request(handle, command, modelId, prompt) { channel.trySend(it) }
            var reply = channel.nextReply()
            while (reply != null && !reply.done) {
                onUpdate(reply)
                reply = channel.nextReply()
            }
            result = reply?.takeUnless { it.failed }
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
