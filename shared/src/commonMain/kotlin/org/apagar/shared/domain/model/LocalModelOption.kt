package org.apagar.shared.domain.model

/**
 * A model the app can download and run on-device.
 *
 * Each option carries everything needed to provision it: where to fetch it, where to store it, how
 * big it is (so the user is told before they commit bandwidth) and how much RAM the device needs
 * before it is worth offering.
 */
data class LocalModelOption(
    /** Stable identifier, used to select the option through configuration. */
    val id: String,
    /** Name shown to the user. */
    val displayName: String,
    /** Where the model file is downloaded from. */
    val downloadUrl: String,
    /** File name inside the app's private storage. */
    val fileName: String,
    /** Size of the download in bytes, used to warn the user. */
    val sizeBytes: Long,
    /** Total device RAM required for the model to run without being killed. */
    val minTotalMemoryBytes: Long,
) {
    /** The download size in megabytes, rounded, for display. */
    val sizeMegabytes: Long get() = sizeBytes / BYTES_PER_MEGABYTE

    /** The download size, phrased for a chooser row. */
    val sizeGigabytes: String get() = "${sizeMegabytes} MB"

    /** The RAM this option needs, in whole gigabytes, phrased for a chooser row. */
    val requiredMemoryGigabytes: Long get() = minTotalMemoryBytes / BYTES_PER_GIGABYTE

    private companion object {
        const val BYTES_PER_MEGABYTE = 1024L * 1024L
        const val BYTES_PER_GIGABYTE = 1024L * 1024L * 1024L
    }
}

/**
 * The models this app knows how to run.
 *
 * Two tiers, so the app has something to offer on every device:
 *
 * * **Gemma 4 E2B** — Google's current open-weights small model. The LiteRT-LM conversion is
 *   published by Google's own AI Edge organisation and is ungated, so it downloads with no token
 *   and no licence click-through. It is large (2.4 GB) and wants a high-RAM device, but it is the
 *   better model.
 * * **Qwen3 0.6B** — Apache-2.0, small (585 MB) and cheap in RAM, so it is what an 8 GB device can
 *   actually run.
 *
 * The device picks the best option it can run; the choice can be overridden through configuration
 * when a deployment wants to pin a specific model.
 */
object LocalModelCatalogue {

    /** Gemma 4 E2B: Google's open-weights model, the best quality the app can offer. */
    val GEMMA_4_E2B = LocalModelOption(
        id = "gemma-4-e2b",
        displayName = "Gemma 4 E2B",
        downloadUrl =
            "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/" +
                "gemma-4-E2B-it.litertlm",
        fileName = "gemma-4-E2B-it.litertlm",
        sizeBytes = 2_366_900_000L,
        minTotalMemoryBytes = 10L * 1024 * 1024 * 1024,
    )

    /** Qwen3 0.6B: Apache-2.0 and small enough for an 8 GB device. */
    val QWEN3_0_6B = LocalModelOption(
        id = "qwen3-0.6b",
        displayName = "Qwen3 0.6B",
        downloadUrl =
            "https://huggingface.co/gbpeck/Qwen3-0.6B-litertlm-jinja/resolve/main/" +
                "Qwen3-0.6B.litertlm",
        fileName = "Qwen3-0.6B.litertlm",
        sizeBytes = 613_630_000L,
        minTotalMemoryBytes = 4L * 1024 * 1024 * 1024,
    )

    /** Every known option, best first. */
    val all: List<LocalModelOption> = listOf(GEMMA_4_E2B, QWEN3_0_6B)

    /** The option with [id], or null when the id is unknown. */
    fun byId(id: String): LocalModelOption? = all.firstOrNull { it.id == id }
}
