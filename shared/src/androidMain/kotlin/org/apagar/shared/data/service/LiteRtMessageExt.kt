package org.apagar.shared.data.service

import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Message
import org.apagar.shared.domain.service.ChatExchange

internal fun conversationConfig(history: List<ChatExchange>) = ConversationConfig(
    initialMessages = history.flatMap { listOf(Message.user(it.question), Message.model(it.answer)) },
)

/**
 * Extracts the plain text a streaming [Message] carries.
 *
 * Only display text from a response. Never stringify binary content into the chat.
 */
internal fun Message.textOrEmpty(): String =
    contents.contents
        .filterIsInstance<Content.Text>()
        .joinToString(separator = "") { it.text }
