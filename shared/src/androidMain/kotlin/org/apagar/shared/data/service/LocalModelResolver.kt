package org.apagar.shared.data.service

import android.content.Context
import org.apagar.shared.domain.model.GemmaModelConfig
import org.apagar.shared.domain.model.LocalModelCatalogue
import org.apagar.shared.domain.model.LocalModelOption
import org.apagar.shared.domain.repository.LocalModelSelectionRepository

/**
 * Works out which model the engine should actually run.
 *
 * Three things can influence the answer, in priority order:
 *
 * 1. the user's own choice, persisted across restarts;
 * 2. a model pinned by configuration, for deployments that pin one deliberately;
 * 3. otherwise, the best option the device's RAM allows, taken from the catalogue in order.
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

    /**
     * The option this device can run.
     *
     * The user's own choice wins, then a pinned [GemmaModelConfig.modelId], and otherwise the
     * catalogue is walked best-first and the first option the device's RAM allows is used.
     */
    suspend fun option(): LocalModelOption? {
        val chosen = selectionRepository?.load()?.resolve()
        val pinned = config.modelId.takeIf { it.isNotBlank() }?.let { LocalModelCatalogue.byId(it) }
        val preferred = chosen ?: pinned
        if (preferred != null) return preferred
        return LocalModelCatalogue.all.firstOrNull {
            deviceCapabilities.totalMemoryBytes >= it.minTotalMemoryBytes
        }
    }

    /** The storage for the selected model, or null when no option fits the device. */
    suspend fun store(): LocalModelStore? {
        val option = option() ?: return null
        return LocalModelStore(
            context = context,
            option = option,
            downloadUrl = config.modelUrl.takeIf { it.isNotBlank() } ?: option.downloadUrl,
        )
    }
}
