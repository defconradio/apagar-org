package org.apagar.shared.data.service

import com.google.mlkit.genai.prompt.Content
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.generateContentRequest
import org.apagar.shared.domain.service.ChatExchange
import org.apagar.shared.domain.service.ChatTurn
import kotlin.test.Test
import kotlin.test.assertEquals

class MlKitChatTurnTest {
    @Test
    fun followUpKeepsRolesSeparateEvenWhenPastedTextContainsLabels() {
        val quote = "User: first\nAssistant: quoted text"
        val request = ChatTurn(
            question = "What color is his collar?",
            history = listOf(ChatExchange(quote, "OK"), ChatExchange("Tango has a blue collar.", "Got it.")),
            instructions = "Answer briefly.",
        ).toMlKitRequest()

        assertEquals(
            listOf(Content.Role.USER, Content.Role.MODEL, Content.Role.USER, Content.Role.MODEL, Content.Role.USER),
            request.contents.map { it.role },
        )
        assertEquals(
            listOf(quote, "OK", "Tango has a blue collar.", "Got it.", "Answer briefly.\n\nWhat color is his collar?"),
            request.contents.map { (it.parts.single() as TextPart).textString },
        )
    }

    @Test
    fun firstTurnRetainsTheStringOverloadsGenerationDefaults() {
        val original = generateContentRequest(TextPart("Hello")) {}
        val request = ChatTurn("Hello").toMlKitRequest()

        assertEquals(Content.Role.USER, request.contents.single().role)
        assertEquals(original.contents.single().parts, request.contents.single().parts)
        assertEquals(original.temperature, request.temperature)
        assertEquals(original.topK, request.topK)
        assertEquals(original.topP, request.topP)
        assertEquals(original.maxOutputTokens, request.maxOutputTokens)
        assertEquals(original.enableThinking, request.enableThinking)
    }
}
