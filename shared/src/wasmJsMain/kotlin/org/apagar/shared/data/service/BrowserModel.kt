@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package org.apagar.shared.data.service

import org.apagar.shared.domain.model.BackendPreference
import org.apagar.shared.domain.model.BrowserBackends
import org.apagar.shared.domain.model.BrowserVariant
import org.apagar.shared.domain.model.CommunityEdition
import org.apagar.shared.domain.model.EngineAvailability
import org.apagar.shared.domain.model.InferenceBackend
import org.apagar.shared.domain.model.LocalModelCatalogue
import org.apagar.shared.domain.model.LocalModelOption
import org.apagar.shared.domain.model.ModelChoice
import org.apagar.shared.domain.model.downloadLabel
import org.apagar.shared.domain.model.downloadSize

private data class Weights(val bytes: Long, val detail: String? = null) {
    val description get() = listOfNotNull(downloadSize(bytes), detail).joinToString(" · ")
}

/** Each browser runtime uses different weights, even when the model ID is the same. */
internal class BrowserModel private constructor(
    val id: String,
    val name: String,
    private val gpuWeights: Weights? = null,
    private val cpuWeights: Weights? = null,
    val cpuThinkingDefault: Boolean? = null,
) {
    var backend = if (gpuWeights == null) InferenceBackend.WASM_CPU else InferenceBackend.WEBGPU
        private set
    val cpu get() = backend == InferenceBackend.WASM_CPU
    private val weights get() = checkNotNull(if (cpu) cpuWeights else gpuWeights)
    val weightBytes get() = weights.bytes
    val requirements get() = when {
        !cpu -> "WebGPU · ${weights.description}"
        legacy && !cached -> "La versión ONNX anterior no es compatible. Descarga GGUF · ${weights.description}"
        else -> "CPU (WASM) · GGUF · ${weights.description}"
    }
    private var preference = WebBackendPreferences.preference(id)
    private val variants = mutableMapOf<InferenceBackend, BrowserVariant>()
    private val active get() = variants.getValue(backend)
    val cached get() = active.cached
    val pendingDownloads get() = variants.values.filter { !it.cached && it.blockedReason == null }
    private val blockedReason get() = active.blockedReason
    private var legacy = false

    val backends: BrowserBackends? get() {
        val cpu = variants[InferenceBackend.WASM_CPU] ?: return null
        val gpu = variants[InferenceBackend.WEBGPU] ?: return null
        return BrowserBackends(preference, backend, cpu, gpu)
    }

    val availability: EngineAvailability
        get() = when {
            blockedReason != null -> EngineAvailability.UNAVAILABLE
            cached -> EngineAvailability.AVAILABLE
            else -> EngineAvailability.DOWNLOADABLE
        }

    suspend fun probe(worker: BrowserModelWorker, runtime: InferenceBackend) {
        val isCpu = runtime == InferenceBackend.WASM_CPU
        val file = (if (isCpu) cpuWeights else gpuWeights) ?: return
        val result = if (isSecureContext() && (!isCpu || hasWasmCpu())) {
            worker.fileCommand("status", id, runtime)
        } else null
        if (isCpu) legacy = result?.legacy == true
        val reason = when {
            !isSecureContext() -> "Usa HTTPS o localhost. Una IP de red local por HTTP no es suficiente."
            !isCpu -> gpuIssue(result)
            result == null -> "La CPU necesita almacenamiento local. Revisa los permisos del navegador."
            result.unsupported -> "El navegador no admite las instrucciones SIMD necesarias para la CPU."
            else -> null
        }
        val threads = if (isCpu) worker.settingsFor(this).threads else null
        variants[runtime] = BrowserVariant(
            runtime, file.bytes, result?.cached == true, reason, WebBackendPreferences.rate(id, threads),
        )
    }

    private fun gpuIssue(result: WorkerReply?): String? = when {
            !hasWebGpu() -> "Tu navegador no ofrece WebGPU. Actualízalo y comprueba la aceleración por hardware."
            result == null -> "No se pudo iniciar WebGPU. Revisa el almacenamiento y los permisos del navegador."
            result.unsupported -> "El navegador no ofrece una GPU para WebGPU. Revisa la aceleración gráfica."
            result.failure == "features" -> "La GPU no admite shader-f16."
            (result.bufferMiB ?: 0) > 0 -> "La GPU debe admitir búferes de al menos ${result.bufferMiB} MiB."
            else -> null
    }

    /** Resolve only at selection boundaries, never partway through a conversation. */
    fun activate() {
        val options = backends ?: return
        val preferred = options.resolve(preference)
        if (preferred == null) preference = BackendPreference.AUTO
        backend = (preferred ?: options.resolve(BackendPreference.AUTO))?.backend ?: backend
    }

    fun choose(mode: BackendPreference): Boolean {
        val next = backends?.resolve(mode) ?: return false
        preference = mode
        backend = next.backend
        WebBackendPreferences.savePreference(id, mode)
        return true
    }

    fun installed(runtime: InferenceBackend) = variants[runtime]?.cached == true

    fun markCached(runtime: InferenceBackend, cached: Boolean) {
        variants[runtime] = variants.getValue(runtime).copy(cached = cached)
        if (!cached && runtime == backend) activate()
    }

    fun refreshCpuRate(worker: BrowserModelWorker) {
        val variant = variants[InferenceBackend.WASM_CPU] ?: return
        val threads = worker.settingsFor(this).threads
        variants[variant.backend] = variant.copy(decodeRate = WebBackendPreferences.rate(id, threads))
    }

    fun recordRate(rate: Double, threads: Int?) {
        if (backends == null || !rate.isFinite() || rate <= 0) return
        val previous = active.decodeRate
        val smoothed = if (previous == null) rate else (previous + rate) / 2
        variants[backend] = active.copy(decodeRate = smoothed)
        WebBackendPreferences.saveRate(id, threads, smoothed)
    }

    private fun subtitle(): String {
        val runtime = if (cpu) "CPU (WASM)" else "WebGPU"
        val status = downloadLabel(weightBytes, cached)
        return if (CommunityEdition.byId(id) == null) "$status · $runtime" else status
    }

    fun choice() = ModelChoice(
        id = id,
        displayName = name,
        subtitle = subtitle(),
        enabled = blockedReason == null,
        blockedReason = blockedReason,
        isAppOwned = true,
        downloadedBytes = weightBytes.takeIf { cached },
        backends = backends,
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
                if (id == CommunityEdition.QWEN_GPU.id) add("La GPU debe admitir shader-f16.")
                if (cpuWeights == null) {
                    add("Este modelo requiere WebGPU. Para usar la CPU, elige Gemma 3, Gemma 4 E2B o Qwen.")
                    add("En Chrome, revisa chrome://gpu. En Linux, comprueba también si Vulkan está habilitado.")
                }
            }
            cpuWeights?.let {
                add("CPU: WebAssembly SIMD y almacenamiento privado (OPFS). GGUF Q4_K_M · ${it.description}.")
                add("La descarga no indica la RAM necesaria. La memoria disponible depende del navegador.")
            }
        },
    )

    companion object {
        private const val QWEN_GPU_BYTES = 335_372_288L
        private const val GEMMA_4_GPU_BYTES = 2_797_577_798L
        private const val MEDGEMMA_BYTES = 4_458_180_626L

        private fun fromGguf(file: LocalModelOption): BrowserModel {
            val edition = CommunityEdition.byId(file.id)
            val gpu = when (file.id) {
                LocalModelCatalogue.GEMMA_4_E2B.id -> Weights(GEMMA_4_GPU_BYTES, "~4 GB de memoria gráfica")
                LocalModelCatalogue.QWEN3_0_6B.id -> Weights(QWEN_GPU_BYTES, "~2 GB de memoria gráfica")
                else -> null
            }
            val detail = when (file.id) {
                LocalModelCatalogue.GEMMA_4_E2B.id -> "Solo texto"
                LocalModelCatalogue.GEMMA_3_270M.id -> "La opción más ligera"
                else -> edition?.publisher
            }
            val thinking = when (edition?.baseId ?: file.id) {
                LocalModelCatalogue.QWEN3_0_6B.id -> true
                LocalModelCatalogue.QWEN3_1_7B.id, LocalModelCatalogue.GEMMA_4_E2B.id -> false
                else -> null
            }
            return BrowserModel(file.id, file.displayName, gpu, Weights(file.sizeBytes, detail), thinking)
        }

        fun catalogue() = ggufModels(GGUF_CATALOGUE).values.map(::fromGguf) + listOf(
            BrowserModel(
                LocalModelCatalogue.MEDGEMMA_2_E4B.id,
                LocalModelCatalogue.MEDGEMMA_2_E4B.displayName,
                gpuWeights = Weights(
                    MEDGEMMA_BYTES,
                    "Conversión experimental de adrboaventura · Solo texto",
                ),
            ),
            BrowserModel(
                CommunityEdition.QWEN_GPU.id,
                "${LocalModelCatalogue.QWEN3_0_6B.displayName} · Abliterated WebGPU",
                gpuWeights = Weights(QWEN_GPU_BYTES, "Jay0628 · WebGPU FP16"),
            ),
        )
    }
}
