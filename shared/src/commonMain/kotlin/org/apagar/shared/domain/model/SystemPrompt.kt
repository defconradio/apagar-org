package org.apagar.shared.domain.model

/** Shared local instructions, independent of the selected model and chat history. */
object SystemPrompt {
    const val DEFAULT = "Responde en español, de forma clara y breve."
    const val MAX_LENGTH = 2_000
    const val MESSAGE_OVERHEAD = 12

    fun valid(text: String): Boolean = text.isNotBlank() && text.length <= MAX_LENGTH

    fun reservedTokens(text: String?): Int =
        if (text == null) 0 else TokenHeuristic.estimate(text) + 2 * MESSAGE_OVERHEAD
}
