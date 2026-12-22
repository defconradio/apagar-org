package org.apagar.shared.domain.model

/**
 * Where the Gemma fallback model comes from.
 *
 * The model is roughly 2.4 GB, so it can never ship inside the APK: Google Play rejects bundles of
 * that size, and users on devices that already run Gemini Nano would download it for nothing. It is
 * hosted and fetched on demand instead.
 *
 * The weights are Google's; [modelUrl] points at the LiteRT-LM conversion published by Google's own
 * AI Edge organisation. That build is ungated, so the download needs no token and no licence
 * click-through. The URL can be overridden with the `GEMMA_MODEL_URL` property to point at a
 * deployment's own mirror.
 */
data class GemmaModelConfig(
    val modelUrl: String = "",
) {
    /** True when a download source is configured, so the fallback can actually be provisioned. */
    val isConfigured: Boolean get() = modelUrl.isNotBlank()
}
