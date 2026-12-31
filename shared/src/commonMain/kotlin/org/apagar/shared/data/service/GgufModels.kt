package org.apagar.shared.data.service

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.apagar.shared.domain.model.CommunityEdition
import org.apagar.shared.domain.model.LocalModelCatalogue
import org.apagar.shared.domain.model.LocalModelOption

@Serializable
private data class GgufPin(val url: String, val bytes: Long, val sha256: String)

private const val GEMMA_1B_MEMORY = 4L * 1024 * 1024 * 1024

internal val LocalModelOption.isGguf: Boolean get() = fileName.endsWith(".gguf")

/** Shared GGUF catalogue for Android and browser CPU. Runtime settings remain platform-specific. */
internal fun ggufModels(json: String): Map<String, LocalModelOption> =
    Json.decodeFromString<Map<String, GgufPin>>(json).mapValues { (id, pin) ->
        val edition = CommunityEdition.byId(id)
        val base = LocalModelCatalogue.byId(edition?.baseId ?: id)
        require(base != null || id == "gemma-3-1b")
        val name = base?.displayName ?: "Gemma 3 1B"
        LocalModelOption(
            id = id,
            displayName = if (edition == null) name else "$name · Abliterated CPU",
            downloadUrl = pin.url,
            fileName = "apagar-${pin.sha256}.gguf",
            sizeBytes = pin.bytes,
            minTotalMemoryBytes = base?.minTotalMemoryBytes ?: GEMMA_1B_MEMORY,
            sha256 = pin.sha256,
        )
    }
