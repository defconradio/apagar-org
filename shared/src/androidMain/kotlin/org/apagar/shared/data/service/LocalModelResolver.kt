package org.apagar.shared.data.service

import android.content.Context
import org.apagar.shared.domain.model.GemmaModelConfig
import org.apagar.shared.domain.model.LocalModelCatalogue
import org.apagar.shared.domain.model.LocalModelChooser
import org.apagar.shared.domain.model.LocalModelOption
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

    suspend fun option(): LocalModelOption? {
        val chosen = selectionRepository?.load()?.resolve()
        val pinned = config.modelId.takeIf { it.isNotBlank() }?.let { LocalModelCatalogue.byId(it) }
        val preferred = chosen ?: pinned
        if (preferred != null) return preferred
        val compatible = LocalModelCatalogue.general.filter {
            deviceCapabilities.totalMemoryBytes >= it.minTotalMemoryBytes
        }
        return LocalModelChooser.defaultModel(compatible, LocalModelOption::id) { storeFor(it).isDownloaded() }
    }

    /** The storage for the selected model, or null when no option fits the device. */
    suspend fun store(): LocalModelStore? = option()?.let(::storeFor)

    internal fun storeFor(option: LocalModelOption) = LocalModelStore(
        context = context,
        option = option,
        downloadUrl = config.modelUrl.takeIf { it.isNotBlank() } ?: option.downloadUrl,
    )
}
