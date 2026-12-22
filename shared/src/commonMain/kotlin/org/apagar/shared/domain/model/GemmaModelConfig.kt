package org.apagar.shared.domain.model

/**
 * Where the Gemma fallback model comes from.
 *
 * The model is roughly 2.4 GB, so it can never ship inside the APK: Google Play rejects bundles of
 * that size, and users on devices that already run Gemini Nano would download it for nothing. It is
 * hosted and fetched on demand instead.
 *
 * [modelUrl] is empty by default and is supplied through configuration (`GEMMA_MODEL_URL`). The
 * weights are Google's; the LiteRT-LM conversions are published by Google's AI Edge organisation,
 * so the URL points at a mirror rather than at Google's own storage. The app must not pretend it
 * can download a model when no source is configured, which is why an empty URL is reported as
 * unavailable rather than downloadable.
 */
data class GemmaModelConfig(
    val modelUrl: String = "",
) {
    /** True when a download source is configured, so the fallback can actually be provisioned. */
    val isConfigured: Boolean get() = modelUrl.isNotBlank()
}
