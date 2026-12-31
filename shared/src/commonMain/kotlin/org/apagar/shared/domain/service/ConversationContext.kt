package org.apagar.shared.domain.service

import org.apagar.shared.domain.model.TokenHeuristic

private const val SEPARATOR = "\n\n"
private const val CURRENT_USER = "User: "

data class ChatExchange(val question: String, val answer: String) {
    internal fun asText() = "$CURRENT_USER$question\nAssistant: $answer$SEPARATOR"
}

data class ChatTurn(
    val question: String,
    val history: List<ChatExchange> = emptyList(),
    val instructions: String = "",
) {
    private val prefix get() = if (instructions.isBlank()) "" else instructions + SEPARATOR
    val currentPrompt get() = prefix + question

    /** Preserve the original prompt for engines that only accept plain text. */
    internal fun asText(): String = if (history.isEmpty()) currentPrompt else buildString {
        append(prefix)
        history.forEach { append(it.asText()) }
        append(CURRENT_USER)
        append(question)
    }
}

/** One in-memory window per chat, independent of the selected model's native session. */
internal class ConversationContext {
    private val exchanges = ArrayDeque<ChatExchange>()

    fun remember(question: String, answer: String) {
        if (question.isBlank() || answer.isBlank()) return
        if (exchanges.size == MAX_EXCHANGES) exchanges.removeFirst()
        exchanges.addLast(ChatExchange(question, answer))
    }

    fun turnFor(question: String, globalPrompt: String, tokenBudget: Int): ChatTurn {
        val remaining = tokenBudget - reservedTokens(globalPrompt) - TokenHeuristic.estimate(question)
        val limit = minOf(MAX_HISTORY_TOKENS, remaining)
        var count = 0
        var characters = CURRENT_USER.length
        // Preserve the original budget, including role labels, without parsing text back into turns.
        for (exchange in exchanges.asReversed()) {
            characters += exchange.asText().length
            if (characters > limit * TokenHeuristic.CHARS_PER_TOKEN) break
            count++
        }
        return ChatTurn(question, exchanges.takeLast(count), globalPrompt)
    }

    fun clear() = exchanges.clear()

    companion object {
        private const val MAX_EXCHANGES = 2
        private const val MAX_HISTORY_TOKENS = 1_024

        fun reservedTokens(prompt: String): Int =
            if (prompt.isBlank()) 0 else TokenHeuristic.estimate(prompt + SEPARATOR)
    }
}
