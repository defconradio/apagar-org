package org.apagar.shared.data.service

import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Message

/**
 * Extracts the plain text a streaming [Message] carries.
 *
 * LiteRT-LM models a message as a list of typed [Content] parts (text, image, audio). This app only
 * ever sends text, so anything that is not text is ignored rather than stringified, which would
 * leak binary payloads into the chat.
 */
internal fun Message.textOrEmpty(): String =
    contents.contents
        .filterIsInstance<Content.Text>()
        .joinToString(separator = "") { it.text }
