package org.apagar.shared.domain.service

import kotlinx.serialization.Serializable
import org.apagar.shared.domain.model.TokenHeuristic

@Serializable
data class PromptMessage(val role: String, val content: String)

/** Per-chat state, independent of the lifetime of any loaded model. */
internal class ConversationContext {
    private val turns = ArrayDeque<Pair<String, String>>()

    fun remember(question: String, answer: String) {
        if (turns.size == MAX_TURNS) turns.removeFirst()
        turns.addLast(question to answer)
    }

    fun clear() = turns.clear()

    fun messages(prompt: String, tokenBudget: Int, includeContext: Boolean): List<PromptMessage> {
        val messages = mutableListOf(PromptMessage("user", prompt))
        if (!includeContext) return messages
        // Never truncate the current question to accommodate history.
        val remaining = tokenBudget - TokenHeuristic.estimate(prompt) - MESSAGE_OVERHEAD
        var room = minOf(remaining, MAX_HISTORY_TOKENS)
        for ((question, answer) in turns.asReversed()) {
            val cost = TokenHeuristic.estimate(question) + TokenHeuristic.estimate(answer) + 2 * MESSAGE_OVERHEAD
            if (cost > room) break
            messages.add(0, PromptMessage("assistant", answer))
            messages.add(0, PromptMessage("user", question))
            room -= cost
        }
        return messages
    }

    private companion object {
        const val MAX_TURNS = 2
        const val MAX_HISTORY_TOKENS = 512
        const val MESSAGE_OVERHEAD = 12
    }
}

/** Text-only APIs receive the same history without requiring a chat-template implementation. */
internal fun List<PromptMessage>.asPrompt(): String {
    if (size == 1) return single().content
    return joinToString("\n") {
        when (it.role) {
            "user" -> "Usuario: ${it.content}"
            "assistant" -> "Asistente: ${it.content}"
            else -> it.content
        }
    }
}
