package org.apagar.shared

import androidx.compose.ui.graphics.Color
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.apagar.shared.presentation.ChatMessage
import org.apagar.shared.presentation.ChatRole
import org.apagar.shared.presentation.ui.displayText
import org.apagar.shared.presentation.ui.formatChatText
import org.apagar.shared.presentation.ui.triageExamples

class TriageFormattingTest {
    private val example = ChatMessage(1, ChatRole.USER, triageExamples.first().prompt)
    private fun answer(value: String) = ChatMessage(
        2, ChatRole.ASSISTANT,
        "**Texto corregido:** Paciente con enrojecimiento.\n**Gravedad:** $value\n" +
            "**Especialista:** Dermatología\n**Motivo clave:** Mancha de color rojo",
    )

    @Test
    fun onlyTheExplicitSeverityGetsTheColorEvenWhenAnotherColorAppearsInTheCase() {
        val colors = listOf("Rojo", "Naranja", "Amarillo", "[Verde]").map { value ->
            val result = formatChatText(answer(value), example, false)
            val highlight = result.spanStyles.single { it.item.background != Color.Unspecified }
            assertEquals(value, result.text.substring(highlight.start, highlight.end))
            assertFalse("**" in result.text)
            highlight.item.background
        }
        assertEquals(4, colors.distinct().size)
    }

    @Test
    fun splitTranscriptionKeepsItsOriginalNewlineAndHighlightOffsets() {
        val raw = answer("Amarillo").text.replace("** Paciente", "**\nPaciente")
        val result = formatChatText(answer("Amarillo").copy(text = raw), example, false)
        assertTrue(result.text.startsWith("Texto corregido:\nPaciente"))
        val highlight = result.spanStyles.single { it.item.background != Color.Unspecified }
        assertEquals("Amarillo", result.text.substring(highlight.start, highlight.end))
    }

    @Test
    fun unrelatedAmbiguousOrPartialRepliesAreNeverClassified() {
        val message = answer("Rojo")
        val ordinary = example.copy(text = "¿Qué es el triaje?")
        val results = listOf(
            formatChatText(message, ordinary, false),
            formatChatText(message.copy(text = message.text.substringBefore("**Motivo")), example, false),
            formatChatText(answer("Amarillo o rojo"), example, false),
            formatChatText(answer("Verde\nGravedad: Rojo"), example, false),
            formatChatText(answer("[color]"), example, false),
        )
        results.forEach { result -> assertTrue(result.spanStyles.none { it.item.background != Color.Unspecified }) }
        assertEquals(message.text, formatChatText(message, example, true).text)
        assertEquals("**literal**", formatChatText(ordinary.copy(text = "**literal**"), null, false).text)
    }

    @Test
    fun starterAndSentBubbleShowTheSameFormattedInstructionsAndCase() {
        for (card in triageExamples) {
            val text = card.displayText()
            assertEquals(text, formatChatText(example.copy(text = card.prompt), null, false))
            assertTrue("Gravedad:" in text.text && "Paciente" in text.text)
            assertFalse("**" in text.text)
        }
    }
}
