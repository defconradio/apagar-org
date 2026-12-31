package org.apagar.shared.domain.model

/** Each community conversion is a distinct checkpoint, not a backend of the standard model. */
enum class CommunityEdition(val id: String, val baseId: String, val runtime: String, val publisher: String) {
    GEMMA_SMALL("gemma-3-270m-abliterated-cpu", "gemma-3-270m", "CPU", "Huihui"),
    GEMMA_4("gemma-4-e2b-abliterated-cpu", "gemma-4-e2b", "CPU", "Huihui"),
    QWEN_SMALL("qwen3-0.6b-abliterated-cpu", "qwen3-0.6b", "CPU", "mlabonne"),
    QWEN_LARGE("qwen3-1.7b-abliterated-cpu", "qwen3-1.7b", "CPU", "mlabonne"),
    QWEN_GPU("qwen3-0.6b-abliterated-webgpu", "qwen3-0.6b", "WebGPU FP16", "Jay0628"),
    GEMMA_ANDROID("gemma-4-e2b-abliterated-litert", "gemma-4-e2b", "LiteRT-LM GPU", "csabag76");

    companion object {
        fun byId(id: String) = entries.firstOrNull { it.id == id }
    }
}

data class ModelFamily(val standard: ModelChoice, val editions: List<ModelChoice>) {
    fun current(selectedId: String?) = editions.firstOrNull { it.id == selectedId } ?: standard
}

// Presentation order only. Android appends GGUF-only models after the LiteRT-LM catalogue.
private val pickerOrder = listOf(PlatformModel.ID, LocalModelCatalogue.GEMMA_4_E2B.id, "gemma-3-1b")

/** Keep the flat engine catalogue for selection and deletion, but show one row per family. */
fun LocalModelMenu.families(): List<ModelFamily> {
    val editions = choices.filter { it.edition != null }.groupBy { it.edition?.baseId }
    return choices.filter { it.edition == null }
        .sortedBy { pickerOrder.indexOf(it.id).takeIf { index -> index >= 0 } ?: Int.MAX_VALUE }
        .map { ModelFamily(it, editions[it.id].orEmpty()) }
}
