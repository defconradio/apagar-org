package org.apagar.shared

import org.apagar.shared.domain.model.BackendPreference
import org.apagar.shared.domain.model.BrowserBackends
import org.apagar.shared.domain.model.BrowserVariant
import org.apagar.shared.domain.model.InferenceBackend
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class BrowserBackendsTest {
    private val cpu = BrowserVariant(InferenceBackend.WASM_CPU, 3000, true, null, 6.8)
    private val gpu = BrowserVariant(InferenceBackend.WEBGPU, 2800, true, null, 2.5)
    private val options = BrowserBackends(BackendPreference.AUTO, gpu.backend, cpu, gpu)

    @Test
    fun androidAvoidsRedownloadingAndKeepsLiteRtAsTheTieBreaker() {
        val gguf = cpu.copy(backend = InferenceBackend.LLAMA_CPU, decodeRate = null)
        val lite = gpu.copy(backend = InferenceBackend.GEMMA_LITERT, decodeRate = null)
        val android = BrowserBackends(BackendPreference.AUTO, lite.backend, gguf, lite)
        assertEquals(lite, android.resolve(BackendPreference.AUTO))
        assertEquals(gguf, android.copy(gpu = lite.copy(cached = false)).resolve(BackendPreference.AUTO))
        assertEquals(gguf, android.resolve(BackendPreference.CPU))
        assertEquals(lite, android.resolve(BackendPreference.LITERT))
        assertNull(android.resolve(BackendPreference.WEBGPU))
        assertNull(options.resolve(BackendPreference.LITERT))
    }

    @Test
    fun autoComparesMeasuredRatesOnlyWhenBothAreKnown() {
        assertEquals(cpu, options.resolve(BackendPreference.AUTO))
        val unmeasured = options.copy(gpu = gpu.copy(decodeRate = null))
        assertEquals(unmeasured.gpu, unmeasured.resolve(BackendPreference.AUTO))
        val fasterGpu = options.copy(gpu = gpu.copy(decodeRate = 12.0))
        assertEquals(fasterGpu.gpu, fasterGpu.resolve(BackendPreference.AUTO))
        assertEquals(cpu, fasterGpu.resolve(BackendPreference.CPU))
    }

    @Test
    fun autoAvoidsAnotherDownloadWhileManualChoiceCanOfferOne() {
        val gpuOnly = options.copy(cpu = cpu.copy(cached = false))
        assertEquals(gpu, gpuOnly.resolve(BackendPreference.AUTO))
        assertEquals(gpuOnly.cpu, gpuOnly.resolve(BackendPreference.CPU))
        assertEquals(listOf(gpu), gpuOnly.installed)
        val cpuOnly = options.copy(gpu = gpu.copy(cached = false), cpu = cpu.copy(decodeRate = null))
        assertEquals(cpuOnly.cpu, cpuOnly.resolve(BackendPreference.AUTO))
    }

    @Test
    fun unavailableBackendCannotBeForcedButItsDownloadCanStillBeRemoved() {
        val blocked = options.copy(gpu = gpu.copy(blockedReason = "No adapter"))
        assertNull(blocked.resolve(BackendPreference.WEBGPU))
        assertEquals(cpu, blocked.resolve(BackendPreference.AUTO))
        assertEquals(listOf(cpu, blocked.gpu), blocked.installed)
        val neither = blocked.copy(cpu = cpu.copy(blockedReason = "No SIMD"))
        assertNull(neither.resolve(BackendPreference.AUTO))
    }
}
