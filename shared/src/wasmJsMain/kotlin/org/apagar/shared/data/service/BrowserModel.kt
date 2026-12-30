@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package org.apagar.shared.data.service

import org.apagar.shared.domain.model.EngineAvailability
import org.apagar.shared.domain.model.InferenceBackend
import org.apagar.shared.domain.model.LocalModelCatalogue
import org.apagar.shared.domain.model.ModelChoice

private data class Weights(val bytes: Long, val description: String)

/** Each browser runtime uses different weights, even when the model ID is the same. */
internal class BrowserModel private constructor(
    val id: String,
    val name: String,
    private val gpuWeights: Weights? = null,
    private val cpuWeights: Weights? = null,
) {
    var backend = if (gpuWeights == null) InferenceBackend.WASM_CPU else InferenceBackend.WEBGPU
        private set
    val cpu get() = backend == InferenceBackend.WASM_CPU
    private val weights get() = checkNotNull(if (cpu) cpuWeights else gpuWeights)
    val weightBytes get() = weights.bytes
    val requirements get() = if (cpu) "CPU (WASM) · ${weights.description}" else weights.description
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
        if (!isSecureContext()) {
            blockedReason = "Usa HTTPS o localhost. Una IP de red local por HTTP no es suficiente."
            return
        }
        if (gpuWeights != null) probeGpu(worker)
        if (cpuWeights != null && (gpuWeights == null || gpuReason != null)) probeCpu(worker)
    }

    private suspend fun probeGpu(worker: BrowserModelWorker) {
        backend = InferenceBackend.WEBGPU
        val result = if (hasWebGpu()) worker.execute("status", this) else null
        cached = result?.cached == true
        gpuReason = when {
            !hasWebGpu() -> "Tu navegador no ofrece WebGPU. Actualízalo y comprueba la aceleración por hardware."
            result == null -> "No se pudo iniciar WebGPU. Revisa el almacenamiento y los permisos del navegador."
            result.unsupported -> "El navegador no ofrece una GPU para WebGPU. Revisa la aceleración gráfica."
            result.failure == "features" -> "La GPU no admite shader-f16."
            (result.bufferMiB ?: 0) > 0 -> "La GPU debe admitir búferes de al menos ${result.bufferMiB} MiB."
            else -> null
        }
        blockedReason = gpuReason
    }

    private suspend fun probeCpu(worker: BrowserModelWorker) {
        backend = InferenceBackend.WASM_CPU
        val status = if (hasWasmCpu()) worker.execute("status", this) else null
        cached = status?.cached == true
        blockedReason = when {
            status == null -> "La CPU necesita almacenamiento local. Revisa los permisos del navegador."
            status.unsupported -> "El navegador no admite las instrucciones SIMD necesarias para la CPU."
            else -> null
        }
    }

    private fun subtitle(): String {
        val runtime = if (cpu) "CPU (WASM)" else "WebGPU"
        val state = when {
            cached -> "$runtime · Descargado en este navegador"
            cpu -> requirements
            else -> "$runtime · ${weights.description}"
        }
        return if (cpu && gpuReason != null) "$state. $gpuReason" else state
    }

    fun choice() = ModelChoice(
        id = id,
        displayName = name,
        subtitle = subtitle(),
        enabled = blockedReason == null,
        blockedReason = blockedReason,
        isAppOwned = true,
        requirements = buildList {
            add("HTTPS o localhost, procesos web en segundo plano y almacenamiento local habilitado.")
            gpuWeights?.let {
                add("WebGPU con aceleración por hardware. ${it.description}.")
                if (id == LocalModelCatalogue.GEMMA_4_E2B.id) {
                    add("La GPU debe admitir búferes de almacenamiento de al menos 192 MiB.")
                }
                if (id == LocalModelCatalogue.MEDGEMMA_2_E4B.id) {
                    add("WebGPU con shader-f16 y búferes de al menos 320 MiB. Se recomiendan 8 GB de memoria gráfica.")
                }
                if (cpuWeights == null) {
                    add("Este modelo requiere WebGPU. Para usar la CPU, elige Gemma 3 o Qwen.")
                    add("En Chrome, revisa chrome://gpu. En Linux, comprueba también si Vulkan está habilitado.")
                }
            }
            cpuWeights?.let {
                add("CPU: WebAssembly SIMD y Cache Storage. ${it.description}.")
                add("La descarga no indica la RAM necesaria. La memoria disponible depende del navegador.")
            }
        },
    )

    companion object {
        private const val QWEN_GPU_BYTES = 335_372_288L
        private const val QWEN_CPU_BYTES = 617_687_478L
        private const val GEMMA_4_BYTES = 2_797_577_798L
        private const val MEDGEMMA_BYTES = 4_458_180_626L
        private const val GEMMA_270M_BYTES = 323_175_770L
        private const val GEMMA_1B_BYTES = 859_454_179L

        fun catalogue() = listOf(
            BrowserModel(
                LocalModelCatalogue.GEMMA_4_E2B.id,
                LocalModelCatalogue.GEMMA_4_E2B.displayName,
                gpuWeights = Weights(GEMMA_4_BYTES, "2,8 GB de descarga · ~4 GB de memoria gráfica"),
            ),
            BrowserModel(
                "gemma-3-270m", "Gemma 3 270M",
                cpuWeights = Weights(GEMMA_270M_BYTES, "~345 MB de descarga · La opción más ligera"),
            ),
            BrowserModel(
                "gemma-3-1b", "Gemma 3 1B",
                cpuWeights = Weights(GEMMA_1B_BYTES, "~880 MB de descarga"),
            ),
            BrowserModel(
                LocalModelCatalogue.QWEN3_0_6B.id,
                LocalModelCatalogue.QWEN3_0_6B.displayName,
                gpuWeights = Weights(QWEN_GPU_BYTES, "350 MB de descarga · ~2 GB de memoria gráfica"),
                cpuWeights = Weights(QWEN_CPU_BYTES, "~630 MB de descarga · Más lento que WebGPU"),
            ),
            BrowserModel(
                LocalModelCatalogue.MEDGEMMA_2_E4B.id,
                LocalModelCatalogue.MEDGEMMA_2_E4B.displayName,
                gpuWeights = Weights(
                    MEDGEMMA_BYTES,
                    "4,46 GB · Conversión experimental de adrboaventura · Solo texto",
                ),
            ),
        )
    }
}
