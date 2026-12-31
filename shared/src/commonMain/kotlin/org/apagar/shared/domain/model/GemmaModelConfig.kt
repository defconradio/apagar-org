package org.apagar.shared.domain.model

/**
 * Which local model the Gemma/LiteRT-LM fallback should use.
 *
 * The model is hundreds of megabytes to a few gigabytes, so it can never ship inside the APK. It is
 * hosted and fetched on demand instead.
 *
 * [modelId] selects an entry from [LocalModelCatalogue]. When it is blank the engine prefers an
 * installed model, then Gemma 3 270M. [modelUrl] overrides the download source for deployments
 * that mirror the file themselves.
 *
 * The catalogue uses public downloads. Mirrors must serve the same bytes for models with a
 * pinned checksum.
 */
data class GemmaModelConfig(
    val modelId: String = "",
    val modelUrl: String = "",
) {
    /** True when a download source is configured, so the fallback can actually be provisioned. */
    val isConfigured: Boolean get() = modelUrl.isNotBlank() || modelId.isNotBlank()
}
