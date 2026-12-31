package org.apagar.shared.data.service

import android.content.Context
import org.apagar.shared.domain.model.BackendPreference
import org.apagar.shared.domain.model.BrowserBackends
import org.apagar.shared.domain.model.BrowserVariant
import org.apagar.shared.domain.model.CommunityEdition
import org.apagar.shared.domain.model.GemmaModelConfig
import org.apagar.shared.domain.model.InferenceBackend
import org.apagar.shared.domain.model.LocalModelCatalogue
import org.apagar.shared.domain.model.LocalModelChooser
import org.apagar.shared.domain.model.LocalModelOption
import org.apagar.shared.domain.model.ModelChoice
import org.apagar.shared.domain.model.downloadLabel
import org.apagar.shared.domain.repository.LocalModelSelectionRepository

/**
 * Works out which model the engine should actually run.
 *
 * Three things can influence the answer, in priority order:
 *
 * 1. the user's own choice, persisted across restarts;
 * 2. a model pinned by configuration, for deployments that pin one deliberately;
 * 3. otherwise, an installed model or the lightweight default.
 *
 * Keeping this apart from the engine means the precedence rules can be read in one place instead
 * of being spread across the download and inference paths.
 */
class LocalModelResolver(
    private val context: Context,
    private val config: GemmaModelConfig = GemmaModelConfig(),
    private val selectionRepository: LocalModelSelectionRepository? = null,
    private val deviceCapabilities: DeviceCapabilities = DeviceCapabilities.from(context),
) {
    private val preferences = context.getSharedPreferences("local_ai", Context.MODE_PRIVATE)
    private val gguf by lazy {
        if (config.isConfigured || !LlamaNative.available) emptyMap()
        else context.assets.open("gguf-models.json").bufferedReader().use { ggufModels(it.readText()) }
    }

    suspend fun option(): LocalModelOption? {
        val chosen = selectionRepository?.load()?.modelId?.let { selected(it) }
        val pinned = config.modelId.takeIf { it.isNotBlank() }?.let { LocalModelCatalogue.byId(it) }
        val preferred = chosen ?: pinned
        if (preferred != null && fits(preferred)) return preferred
        val compatible = LocalModelCatalogue.general.filter {
            deviceCapabilities.totalMemoryBytes >= it.minTotalMemoryBytes
        }
        return LocalModelChooser.defaultModel(compatible, LocalModelOption::id) {
            storeFor(selected(it.id) ?: it).isDownloaded()
        }?.let { selected(it.id) }
    }

    internal fun fits(option: LocalModelOption) = LocalModelChooser.fits(
        option, deviceCapabilities.totalMemoryBytes, deviceCapabilities.installedMemoryBytes,
    )

    internal fun selected(id: String, backend: InferenceBackend? = null): LocalModelOption? {
        val lite = LocalModelCatalogue.byId(id)
        val cpu = gguf[id]
        return when (backend) {
            InferenceBackend.LLAMA_CPU -> cpu
            InferenceBackend.GEMMA_LITERT -> lite
            null -> when {
                lite == null -> cpu
                cpu == null -> lite
                backends(cpu, lite).active == InferenceBackend.LLAMA_CPU -> cpu
                else -> lite
            }
            else -> null
        }
    }

    internal fun selectBackend(id: String, preference: BackendPreference): Boolean {
        val cpu = gguf[id]?.takeIf(::fits)
        if (cpu == null || LocalModelCatalogue.byId(id) == null || preference == BackendPreference.WEBGPU) return false
        preferences.edit().putString("runtime.$id", preference.name).apply()
        return true
    }

    private fun backends(cpu: LocalModelOption, lite: LocalModelOption): BrowserBackends {
        val pref = preferences.getString("runtime.${cpu.id}", null)
        val mode = BackendPreference.entries.firstOrNull { it.name == pref } ?: BackendPreference.AUTO
        val options = BrowserBackends(
            mode, InferenceBackend.GEMMA_LITERT,
            BrowserVariant(InferenceBackend.LLAMA_CPU, cpu.sizeBytes, storeFor(cpu).isDownloaded(), null),
            BrowserVariant(InferenceBackend.GEMMA_LITERT, lite.sizeBytes, storeFor(lite).isDownloaded(), null),
        )
        return options.copy(active = options.resolve(mode)?.backend ?: InferenceBackend.GEMMA_LITERT)
    }

    internal fun choices(): List<ModelChoice> {
        val lite = LocalModelChooser.choices(
            deviceCapabilities.totalMemoryBytes, deviceCapabilities.installedMemoryBytes, ::bytes,
        )
        val standard = lite.map { choice ->
            val option = checkNotNull(LocalModelCatalogue.byId(choice.id))
            val variants = gguf[choice.id]?.let { backends(it, option) }
            if (variants?.active == InferenceBackend.LLAMA_CPU) {
                cpuChoice(gguf.getValue(choice.id)).copy(backends = variants)
            } else {
                choice.copy(backends = variants)
            }
        }
        return standard + gguf.values.filter { LocalModelCatalogue.byId(it.id) == null }.map(::cpuChoice)
    }

    private fun bytes(option: LocalModelOption): Long? = storeFor(option).run {
        if (isDownloaded()) file.length() else null
    }

    private fun cpuChoice(option: LocalModelOption): ModelChoice {
        val installed = bytes(option)
        val ram = "Requiere ${option.requiredMemoryGigabytes} GB de RAM."
        val detail = downloadLabel(option.sizeBytes, installed != null)
        val subtitle = if (CommunityEdition.byId(option.id) == null) "$detail · CPU (llama.cpp)" else detail
        return ModelChoice(
            option.id, option.displayName, subtitle, fits(option),
            blockedReason = if (fits(option)) null else ram,
            isAppOwned = true, downloadedBytes = installed,
            requirements = listOf("Android de 64 bits con llama.cpp.", ram),
        )
    }

    /** The storage for the selected model, or null when no option fits the device. */
    suspend fun store(): LocalModelStore? = option()?.let(::storeFor)

    internal val compatibleStores: List<LocalModelStore>
        get() = (LocalModelCatalogue.all + gguf.values).filter(::fits).map(::storeFor)

    internal fun storeFor(option: LocalModelOption) = LocalModelStore(
        directory = context.filesDir,
        option = option,
        downloadUrl = config.modelUrl.takeIf { it.isNotBlank() } ?: option.downloadUrl,
    )
}
