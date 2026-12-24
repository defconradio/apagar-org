package org.apagar.shared.domain.service

import org.apagar.shared.domain.model.TokenHeuristic

/** Keep user input only. Model replies belong to the visible transcript, never the next prompt. */
internal class ConversationContext {
    private val questions = ArrayDeque<String>()

    fun remember(question: String) {
        if (questions.lastOrNull() == question) return
        if (questions.size == MAX_QUESTIONS) questions.removeFirst()
        questions.addLast(question)
    }

    fun clear() = questions.clear()

    fun promptFor(question: String, tokenBudget: Int, globalPrompt: String): String {
        // Gemma requires alternating roles. Send one user message rather than fabricating replies.
        val parts = mutableListOf(question)
        val reserved = MESSAGE_OVERHEAD + reservedTokens(globalPrompt)
        val remaining = tokenBudget - TokenHeuristic.estimate(question) - reserved
        var room = minOf(remaining, MAX_HISTORY_TOKENS)
        for (previous in questions.asReversed().filterNot { it == question }) {
            val cost = TokenHeuristic.estimate(previous + SEPARATOR)
            if (cost > room) break
            parts.add(0, previous)
            room -= cost
        }
        if (globalPrompt.isNotBlank()) parts.add(0, globalPrompt)
        return parts.joinToString(SEPARATOR)
    }

    companion object {
        private const val MAX_QUESTIONS = 2
        private const val SEPARATOR = "\n\n"
        private const val MAX_HISTORY_TOKENS = 512
        private const val MESSAGE_OVERHEAD = 12

        fun reservedTokens(prompt: String): Int =
            if (prompt.isBlank()) 0 else TokenHeuristic.estimate(prompt + SEPARATOR)
    }
}
