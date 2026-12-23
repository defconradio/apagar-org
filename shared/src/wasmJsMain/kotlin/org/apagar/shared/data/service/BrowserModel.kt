@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package org.apagar.shared.data.service

import org.apagar.shared.domain.model.EngineAvailability
import org.apagar.shared.domain.model.InferenceBackend
import org.apagar.shared.domain.model.LocalModelCatalogue
import org.apagar.shared.domain.model.LocalModelOption
import org.apagar.shared.domain.model.ModelChoice

/** Each browser runtime uses different weights, even when the model ID is the same. */
internal class BrowserModel private constructor(
    option: LocalModelOption,
    private val gpuBytes: Long,
    private val gpuRequirements: String,
) {
    val id = option.id
    val name = option.displayName
    var backend = InferenceBackend.WEBGPU
        private set
    val cpu get() = backend == InferenceBackend.WASM_CPU
    val weightBytes get() = if (cpu) CPU_BYTES else gpuBytes
    val requirements get() = if (cpu) "CPU (WASM) · ~630 MB de descarga · Más lento que WebGPU" else gpuRequirements
    var cached = false
    private var blockedReason: String? = null
    private var gpuReason: String? = null

    val availability: EngineAvailability
        get() = when {
            blockedReason != null -> EngineAvailability.UNAVAILABLE
            cached -> EngineAvailability.AVAILABLE
            else -> EngineAvailability.DOWNLOADABLE
        }

    suspend fun probe(worker: BrowserModelWorker) {
        backend = InferenceBackend.WEBGPU
        val result = if (hasWebGpu()) worker.execute("status", this) else null
        cached = result?.cached == true
        gpuReason = when {
            !isSecureContext() -> "WebGPU necesita HTTPS o localhost. Una IP de red local por HTTP no es suficiente."
            !hasWebGpu() -> "Tu navegador no ofrece WebGPU. Actualízalo y comprueba la aceleración por hardware."
            result == null -> "No se pudo iniciar WebGPU. Revisa el almacenamiento y los permisos del navegador."
            result.unsupported -> "WebGPU no encontró una GPU compatible. Revisa los controladores gráficos."
            result.bufferMiB != null -> "La GPU debe admitir búferes de al menos ${result.bufferMiB} MiB."
            else -> null
        }
        blockedReason = gpuReason
        if (gpuReason != null && id == LocalModelCatalogue.QWEN3_0_6B.id && isSecureContext()) {
            backend = InferenceBackend.WASM_CPU
            val status = if (hasWasmCpu()) worker.execute("status", this) else null
            cached = status?.cached == true
            blockedReason = when {
                status == null -> "La CPU necesita almacenamiento local. Revisa los permisos del navegador."
                status.unsupported -> "El navegador no admite las instrucciones SIMD necesarias para la CPU."
                else -> null
            }
        }
    }

    private fun subtitle(): String {
        val runtime = if (cpu) "CPU (WASM)" else "WebGPU"
        val state = when {
            cached -> "$runtime · Descargado en este navegador"
            cpu -> requirements
            else -> "$runtime · $requirements"
        }
        return if (cpu) "$state. $gpuReason" else state
    }

    fun choice() = ModelChoice(
        id = id,
        displayName = name,
        subtitle = subtitle(),
        enabled = blockedReason == null,
        blockedReason = blockedReason,
        isAppOwned = true,
    )

    companion object {
        private const val QWEN_BYTES = 335_372_288L
        private const val CPU_BYTES = 617_687_478L
        private const val GEMMA_BYTES = 2_797_577_798L

        fun catalogue() = listOf(
            BrowserModel(LocalModelCatalogue.QWEN3_0_6B, QWEN_BYTES, "350 MB de descarga · ~2 GB de memoria gráfica"),
            BrowserModel(LocalModelCatalogue.GEMMA_4_E2B, GEMMA_BYTES, "2,8 GB de descarga · ~4 GB de memoria gráfica"),
        )
    }
}
