package org.apagar.shared.domain.model

/**
 * Which local model the Gemma/LiteRT-LM fallback should use.
 *
 * The model is hundreds of megabytes to a few gigabytes, so it can never ship inside the APK. It is
 * hosted and fetched on demand instead.
 *
 * [modelId] selects an entry from [LocalModelCatalogue]. When it is blank the engine picks the best
 * option the device can actually run, so a low-RAM phone gets the small model and a high-RAM phone
 * gets the good one. [modelUrl] overrides the download source outright, for deployments that mirror
 * the file themselves.
 *
 * The weights are Google's; the LiteRT-LM conversions are published by Google's own AI Edge
 * organisation. Those builds are ungated, so the download needs no token and no licence
 * click-through.
 */
data class GemmaModelConfig(
    val modelId: String = "",
    val modelUrl: String = "",
) {
    /** True when a download source is configured, so the fallback can actually be provisioned. */
    val isConfigured: Boolean get() = modelUrl.isNotBlank() || modelId.isNotBlank()
}
