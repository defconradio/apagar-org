@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package org.apagar.shared.data.service

import org.apagar.shared.domain.model.EngineAvailability
import org.apagar.shared.domain.model.LocalModelCatalogue
import org.apagar.shared.domain.model.LocalModelOption
import org.apagar.shared.domain.model.ModelChoice

/** Only identity is shared with Android. WebLLM uses its own q4f32_1 shards and GPU requirements. */
internal class WebGpuModel private constructor(
    option: LocalModelOption,
    val weightBytes: Long,
    val requirements: String,
) {
    val id = option.id
    val name = option.displayName
    var cached = false
    private var blockedReason: String? = null

    val availability: EngineAvailability
        get() = when {
            blockedReason != null -> EngineAvailability.UNAVAILABLE
            cached -> EngineAvailability.AVAILABLE
            else -> EngineAvailability.DOWNLOADABLE
        }

    suspend fun probe(worker: WebGpuWorker) {
        val result = if (hasWebGpu()) worker.execute("status", id) else null
        cached = result?.cached == true
        blockedReason = when {
            !isSecureContext() -> "WebGPU necesita HTTPS o localhost. Una IP de red local por HTTP no es suficiente."
            !hasWebGpu() -> "Tu navegador no ofrece WebGPU. Actualízalo y comprueba la aceleración por hardware."
            result == null -> "No se pudo iniciar WebGPU. Revisa el almacenamiento y los permisos del navegador."
            result.unsupported -> "WebGPU no encontró una GPU compatible. Revisa los controladores gráficos."
            result.bufferMiB != null -> "La GPU debe admitir búferes de al menos ${result.bufferMiB} MiB."
            else -> null
        }
    }

    fun choice() = ModelChoice(
        id = id,
        displayName = name,
        subtitle = if (cached) "WebGPU · Descargado en este navegador" else "WebGPU · $requirements",
        enabled = blockedReason == null,
        blockedReason = blockedReason,
        isAppOwned = true,
    )

    companion object {
        private const val QWEN_BYTES = 335_372_288L
        private const val GEMMA_BYTES = 2_797_577_798L

        fun catalogue() = listOf(
            WebGpuModel(LocalModelCatalogue.QWEN3_0_6B, QWEN_BYTES, "350 MB de descarga · ~2 GB de memoria gráfica"),
            WebGpuModel(LocalModelCatalogue.GEMMA_4_E2B, GEMMA_BYTES, "2,8 GB de descarga · ~4 GB de memoria gráfica"),
        )
    }
}
