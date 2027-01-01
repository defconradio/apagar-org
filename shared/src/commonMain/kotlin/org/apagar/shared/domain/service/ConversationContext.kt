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
class ConversationContext(initialLimit: Int? = null, private val persistLimit: (Int) -> Boolean = { false }) {
    private val exchanges = ArrayDeque<ChatExchange>()
    var limit: Int = initialLimit?.takeIf { it in OPTIONS } ?: DEFAULT_LIMIT
        private set

    fun saveLimit(value: Int): Boolean {
        require(value in OPTIONS)
        limit = value
        // Increasing the limit later must not bring discarded turns back.
        while (exchanges.size > limit) exchanges.removeFirst()
        return persistLimit(value)
    }

    internal fun remember(question: String, answer: String) {
        if (limit == 0) return
        if (question.isBlank() || answer.isBlank()) return
        if (exchanges.size == limit) exchanges.removeFirst()
        exchanges.addLast(ChatExchange(question, answer))
    }

    internal fun turnFor(question: String, globalPrompt: String, tokenBudget: Int): ChatTurn {
        val remaining = tokenBudget - reservedTokens(globalPrompt) - TokenHeuristic.estimate(question)
        val tokenLimit = minOf(MAX_HISTORY_TOKENS, remaining)
        var count = 0
        var characters = CURRENT_USER.length
        // Preserve the original budget, including role labels, without parsing text back into turns.
        for (exchange in exchanges.asReversed()) {
            characters += exchange.asText().length
            if (characters > tokenLimit * TokenHeuristic.CHARS_PER_TOKEN) break
            count++
        }
        return ChatTurn(question, exchanges.takeLast(count), globalPrompt)
    }

    internal fun clear() = exchanges.clear()

    companion object {
        const val DEFAULT_LIMIT = 2
        val OPTIONS = 0..4
        internal const val MAX_HISTORY_TOKENS = 1_024

        fun reservedTokens(prompt: String): Int =
            if (prompt.isBlank()) 0 else TokenHeuristic.estimate(prompt + SEPARATOR)
    }
}
