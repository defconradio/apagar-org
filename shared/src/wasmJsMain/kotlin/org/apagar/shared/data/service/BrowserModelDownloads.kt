@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package org.apagar.shared.data.service

import kotlin.js.JsAny
import kotlin.js.Promise
import kotlin.js.js
import kotlinx.coroutines.await
import org.apagar.shared.domain.model.DownloadOutcome
import org.apagar.shared.domain.model.InferenceBackend
import org.apagar.shared.domain.service.ModelDownloadQueue
import org.apagar.shared.domain.service.PendingModel

private external interface StorageBudget : JsAny {
    val bytes: Double
}

private fun storageBudget(): Promise<StorageBudget> = js(
    """(async () => {
        try {
            const { quota, usage } = await navigator.storage.estimate();
            if (Number.isFinite(quota - usage)) return { bytes: Math.max(0, quota - usage) };
        } catch (_) {}
        return { bytes: -1 };
    })()""",
)

// Firefox can lift the site's group limit. A denial is not a failed file transfer.
private fun persistStorage(): Promise<JsAny?> = js(
    """(async () => {
        try { await navigator.storage.persist(); } catch (_) {}
    })()""",
)

internal class BrowserModelDownloads(
    private val worker: BrowserModelWorker,
    private val catalogue: suspend () -> List<BrowserModel>,
) : ModelDownloadQueue() {
    override val estimatedQuota = true

    override suspend fun requestPersistence() {
        persistStorage().await()
    }

    override suspend fun usableBytes() = storageBudget().await().bytes.toLong()

    override suspend fun pending() = catalogue().flatMap { model ->
        model.pendingDownloads.map { file ->
            val runtime = if (file.backend == InferenceBackend.WASM_CPU) "CPU" else "WebGPU"
            PendingModel(model.id, "${model.name} · $runtime", file.bytes) { report ->
                download(model, file.backend, report)
            }
        }
    }

    private suspend fun download(
        model: BrowserModel,
        backend: InferenceBackend,
        report: (Float?) -> Unit,
    ): DownloadOutcome {
        // WebLLM loads weights on download. Never reuse an engine for another model.
        worker.close()
        return try {
            var failure: String? = null
            val result = worker.fileCommand("download", model.id, backend, { failure = it }) {
                report(it.progress?.toFloat())
            }
            when {
                result?.cached == true -> {
                    model.markCached(backend, true)
                    DownloadOutcome.Completed
                }
                failure == "quota" -> DownloadOutcome.Failed("Se alcanzó el límite de almacenamiento del navegador.")
                else -> DownloadOutcome.Failed("No se pudo descargar el modelo. Revisa el espacio y la red.")
            }
        } finally {
            worker.close()
        }
    }
}
