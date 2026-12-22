package org.apagar.shared.domain.model

/**
 * Which local model the user has chosen.
 *
 * The choice survives restarts, because re-downloading a multi-gigabyte model because a preference
 * was lost would be a poor trade. A null [modelId] means "let the device decide": the catalogue is
 * walked best-first and the first option the device can run is used.
 */
data class LocalModelSelection(
    val modelId: String? = null,
) {
    /** True when the user has not pinned a specific model. */
    val isAutomatic: Boolean get() = modelId == null

    /** The catalogue entry for this selection, or null when the id is unknown or unset. */
    fun resolve(): LocalModelOption? = modelId?.let { LocalModelCatalogue.byId(it) }
}
