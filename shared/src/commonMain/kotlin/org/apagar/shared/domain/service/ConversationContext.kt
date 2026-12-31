package org.apagar.shared.domain.service

import org.apagar.shared.domain.model.TokenHeuristic

/** One in-memory window per chat, independent of the selected model's native session. */
internal class ConversationContext {
    private val exchanges = ArrayDeque<String>()

    fun remember(question: String, answer: String) {
        if (question.isBlank() || answer.isBlank()) return
        if (exchanges.size == MAX_EXCHANGES) exchanges.removeFirst()
        exchanges.addLast("User: $question\nAssistant: $answer$SEPARATOR")
    }

    fun promptFor(question: String, globalPrompt: String, tokenBudget: Int): String {
        val instructions = if (globalPrompt.isBlank()) "" else globalPrompt + SEPARATOR
        val remaining = tokenBudget - reservedTokens(globalPrompt) - TokenHeuristic.estimate(question)
        val limit = minOf(MAX_HISTORY_TOKENS, remaining)
        var history = ""
        // Keep a contiguous suffix of complete exchanges. Count the role labels too.
        for (exchange in exchanges.asReversed()) {
            val candidate = exchange + history
            if (TokenHeuristic.estimate(candidate + CURRENT_USER) > limit) break
            history = candidate
        }
        return if (history.isEmpty()) instructions + question else instructions + history + CURRENT_USER + question
    }

    fun clear() = exchanges.clear()

    companion object {
        private const val MAX_EXCHANGES = 2
        private const val MAX_HISTORY_TOKENS = 1_024
        private const val SEPARATOR = "\n\n"
        private const val CURRENT_USER = "User: "

        fun reservedTokens(prompt: String): Int =
            if (prompt.isBlank()) 0 else TokenHeuristic.estimate(prompt + SEPARATOR)
    }
}
