package org.apagar.shared.domain.model

enum class BackendPreference { AUTO, CPU, WEBGPU }

/** A single browser model can have two independent files and hardware requirements. */
data class BrowserVariant(
    val backend: InferenceBackend,
    val bytes: Long,
    val cached: Boolean,
    val blockedReason: String?,
    val decodeRate: Double? = null,
)

data class BrowserBackends(
    val preference: BackendPreference,
    val active: InferenceBackend,
    val cpu: BrowserVariant,
    val gpu: BrowserVariant,
) {
    val installed: List<BrowserVariant> get() = listOf(cpu, gpu).filter { it.cached }

    fun resolve(mode: BackendPreference): BrowserVariant? = when (mode) {
        BackendPreference.CPU -> cpu.takeIf { it.blockedReason == null }
        BackendPreference.WEBGPU -> gpu.takeIf { it.blockedReason == null }
        BackendPreference.AUTO -> automatic()
    }

    // Never trade an installed model for a new download. Until there are comparable
    // measurements, retain the browser's previous WebGPU-first policy.
    private fun automatic(): BrowserVariant? = when {
        cpu.blockedReason != null -> gpu.takeIf { it.blockedReason == null }
        gpu.blockedReason != null -> cpu
        cpu.cached != gpu.cached -> if (cpu.cached) cpu else gpu
        cpu.decodeRate != null && gpu.decodeRate != null && cpu.decodeRate > gpu.decodeRate -> cpu
        else -> gpu
    }
}
