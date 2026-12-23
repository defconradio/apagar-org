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
        turns.addLast(question.take(MAX_QUESTION) to answer.take(MAX_ANSWER))
    }

    fun clear() = turns.clear()

    fun messages(prompt: String, tokenBudget: Int, includeContext: Boolean): List<PromptMessage> {
        val messages = mutableListOf(PromptMessage("user", prompt))
        if (!includeContext) return messages
        // Never truncate the current question to accommodate history.
        var room = tokenBudget - TokenHeuristic.estimate(prompt) - MESSAGE_OVERHEAD
        val systemCost = TokenHeuristic.estimate(SYSTEM) + MESSAGE_OVERHEAD
        if (room < systemCost) return messages
        room -= systemCost
        for ((question, answer) in turns.asReversed()) {
            val cost = TokenHeuristic.estimate(question) + TokenHeuristic.estimate(answer) + 2 * MESSAGE_OVERHEAD
            if (cost > room) break
            messages.add(0, PromptMessage("assistant", answer))
            messages.add(0, PromptMessage("user", question))
            room -= cost
        }
        messages.add(0, PromptMessage("system", SYSTEM))
        return messages
    }

    private companion object {
        const val SYSTEM = "Responde en español, de forma clara y breve."
        const val MAX_TURNS = 2
        const val MAX_QUESTION = 160
        const val MAX_ANSWER = 240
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
