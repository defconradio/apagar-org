package org.apagar.shared.domain.model

/**
 * Where the Gemma fallback model comes from.
 *
 * The model is roughly 530 MB, so it can never ship inside the APK: Google Play rejects bundles of
 * that size, and users on devices that already run Gemini Nano would download it for nothing. It is
 * hosted and fetched on demand instead.
 *
 * [modelUrl] is empty by default. The Gemma weights are licence-gated on Hugging Face, so a working
 * URL is deployment-specific and must be supplied through configuration — the app must not pretend
 * it can download a model when no source is configured, which is why an empty URL is reported as
 * unavailable rather than downloadable.
 */
data class GemmaModelConfig(
    val modelUrl: String = "",
) {
    /** True when a download source is configured, so the fallback can actually be provisioned. */
    val isConfigured: Boolean get() = modelUrl.isNotBlank()
}
