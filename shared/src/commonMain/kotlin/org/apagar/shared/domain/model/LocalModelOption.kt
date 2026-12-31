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
    /** When present, both the digest and size are exact and checked before installation. */
    val sha256: String? = null,
) {
    val sizeLabel: String get() = downloadSize(sizeBytes)

    /** The RAM this option needs, in whole gigabytes, phrased for a chooser row. */
    val requiredMemoryGigabytes: Long get() = minTotalMemoryBytes / BYTES_PER_GIGABYTE

    private companion object {
        const val BYTES_PER_GIGABYTE = 1024L * 1024L * 1024L
    }
}

/**
 * The models this app knows how to run.
 *
 * Four general-purpose models, an opt-in community edition of Gemma 4 and a medical research model:
 *
 * * **Gemma 4 E2B** — Google's current open-weights small model. The LiteRT-LM conversion is
 *   published by Google's own AI Edge organisation and is ungated, so it downloads with no token
 *   and no licence click-through. It is large (2.4 GB) and wants a high-RAM device, but it is the
 *   better model.
 * * **Qwen3 1.7B** — the larger, optional Qwen GPU export with a separate verified download.
 * * **Qwen3 0.6B** — Apache-2.0, small (328 MiB) and cheap in RAM, so it is what an 8 GB device can
 *   actually run. The LiteRT-LM conversion changed names between releases, which also means a
 *   device never mistakes the older INT8 file in its cache for this build.
 * * **Gemma 3 270M** — the smallest option, for devices short on RAM. Its generic CPU Q8
 *   LiteRT-LM conversion comes from a third-party Hugging Face mirror, pinned to a fixed commit
 *   so the file the app downloads cannot silently change under it.
 *
 * Menu order is independent of the default selection in [LocalModelChooser].
 */
object LocalModelCatalogue {

    /** Gemma 4 E2B: Google's open-weights model, the best quality the app can offer. */
    val GEMMA_4_E2B = LocalModelOption(
        id = "gemma-4-e2b",
        displayName = "Gemma 4 E2B",
        downloadUrl =
            "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/" +
                "c6a1202a829ddd234650c1adaebfa7215c935c8b/gemma-4-E2B-it.litertlm",
        fileName = "gemma-4-E2B-it.litertlm",
        sizeBytes = 2_481_831_936L,
        sha256 = "3bbd6af6e175fec302cf1a0ebbbf13a0dd15a446215e20abec980042d9f27415",
        minTotalMemoryBytes = 10L * 1024 * 1024 * 1024,
    )

    val QWEN3_1_7B = LocalModelOption(
        id = "qwen3-1.7b",
        displayName = "Qwen3 1.7B",
        downloadUrl =
            "https://huggingface.co/litert-community/Qwen3-1.7B/resolve/" +
                "3e71fdc616e563401dead2e0992fbf39c79390f6/Qwen3-1.7B_dynamic_wi4b32_afp32.litertlm",
        fileName = "Qwen3-1.7B_dynamic_wi4b32_afp32.litertlm",
        sizeBytes = 977_184_032L,
        minTotalMemoryBytes = 6L * 1024 * 1024 * 1024,
        sha256 = "2a72330b504a6596d53a2c00923c57173b10f1b83e6a541213ffec08d1fc5de8",
    )

    /** Qwen3 0.6B: Apache-2.0 and small enough for an 8 GB device. */
    val QWEN3_0_6B = LocalModelOption(
        id = "qwen3-0.6b",
        displayName = "Qwen3 0.6B",
        downloadUrl =
            "https://huggingface.co/litert-community/Qwen3-0.6B/resolve/" +
                "8d42ab5f1db14cad987fac57aeb17d070f9e180d/Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm",
        fileName = "Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm",
        sizeBytes = 343_490_560L,
        sha256 = "bf1aba9ce8d963124407353c6aa4cbf72eba78db21ae133de983eac672ce83e0",
        minTotalMemoryBytes = 4L * 1024 * 1024 * 1024,
    )

    /** Gemma 3 270M: tiny CPU-only build, small enough for a 4 GB device. */
    val GEMMA_3_270M = LocalModelOption(
        id = "gemma-3-270m",
        displayName = "Gemma 3 270M",
        downloadUrl =
            "https://huggingface.co/apbaxel/gemma-3-270m-it/resolve/" +
                "317037f744f67e02cd798c8faf881ca5a6e04141/gemma3-270m-it-q8.litertlm",
        fileName = "gemma3-270m-it-q8.litertlm",
        sizeBytes = 304_005_120L,
        sha256 = "757e9119fa5bd667a2774fb470ac4afcd3190a21c677f8e69a5d6bc908abdd63",
        minTotalMemoryBytes = 3L * 1024 * 1024 * 1024,
    )

    // Public mirror of LiteRT Community revision 077ef7b1dcf9f25bc846966d45fbe7f9264a3ddc.
    val MEDGEMMA_2_E4B = LocalModelOption(
        id = "medgemma-2-e4b",
        displayName = "MedGemma 2 E4B",
        downloadUrl =
            "https://huggingface.co/fidele007/medgemma-2-e4b-it-litert-lm/resolve/" +
                "6cd80e31f8208cdd13d04706355911b1a3f15553/medgemma-2-e4b-it.litertlm",
        fileName = "medgemma-2-e4b-it.litertlm",
        sizeBytes = 4_692_606_976L,
        minTotalMemoryBytes = 12L * 1024 * 1024 * 1024,
        sha256 = "559f7104cf562b26d201019879ab3f122b5566817915bdb3b86099c3e6f4d793",
    )

    val GEMMA_4_COMMUNITY = GEMMA_4_E2B.copy(
        id = CommunityEdition.GEMMA_ANDROID.id,
        displayName = "Gemma 4 E2B · Abliterated",
        downloadUrl =
            "https://huggingface.co/csabag76/gemma-4-E2B-it-abliterated-litert-lm/resolve/" +
                "6e6d6e68ab2ff9873e01d69d6c3421658fb4c840/gemma-4-E2B-it-abliterated.litertlm",
        fileName = "gemma-4-E2B-it-abliterated.litertlm",
        sizeBytes = 2_588_147_712L,
        sha256 = "0ebc29dcd1533a46a84b0078656ffa7010eaa07282fd2b0b6586556373409fd9",
    )

    val general = listOf(GEMMA_4_E2B, GEMMA_3_270M, QWEN3_1_7B, QWEN3_0_6B)
    val all = general + listOf(MEDGEMMA_2_E4B, GEMMA_4_COMMUNITY)

    /** The option with [id], or null when the id is unknown. */
    fun byId(id: String): LocalModelOption? = all.firstOrNull { it.id == id }
}
