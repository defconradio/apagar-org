package org.apagar.shared.data.service

import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Message

/**
 * Extracts the plain text a streaming [Message] carries.
 *
 * Only display text from a response. Never stringify binary content into the chat.
 */
internal fun Message.textOrEmpty(): String =
    contents.contents
        .filterIsInstance<Content.Text>()
        .joinToString(separator = "") { it.text }
