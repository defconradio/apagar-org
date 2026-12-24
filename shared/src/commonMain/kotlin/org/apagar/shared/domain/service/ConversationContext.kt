package org.apagar.shared.domain.service

import org.apagar.shared.domain.model.TokenHeuristic

/** The visible transcript is never replayed to an inference engine. */
internal object ConversationContext {
    private const val SEPARATOR = "\n\n"

    fun promptFor(question: String, globalPrompt: String): String =
        if (globalPrompt.isBlank()) question else globalPrompt + SEPARATOR + question

    fun reservedTokens(prompt: String): Int =
        if (prompt.isBlank()) 0 else TokenHeuristic.estimate(prompt + SEPARATOR)
}
