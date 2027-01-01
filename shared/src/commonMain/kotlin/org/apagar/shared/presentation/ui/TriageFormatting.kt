package org.apagar.shared.presentation.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import org.apagar.shared.presentation.ChatMessage
import org.apagar.shared.presentation.ChatRole
import org.apagar.shared.presentation.ui.theme.TriagePalette

private val labels = listOf("Texto corregido:", "Gravedad:", "Especialista:", "Motivo clave:")
private val severityStyle = mapOf(
    "rojo" to SpanStyle(color = Color(TriagePalette.RED), background = Color(TriagePalette.RED_SURFACE)),
    "naranja" to SpanStyle(color = Color(TriagePalette.ORANGE), background = Color(TriagePalette.ORANGE_SURFACE)),
    "amarillo" to SpanStyle(color = Color(TriagePalette.YELLOW), background = Color(TriagePalette.YELLOW_SURFACE)),
    "verde" to SpanStyle(color = Color(TriagePalette.GREEN), background = Color(TriagePalette.GREEN_SURFACE)),
)

private fun isTriageExample(message: ChatMessage?): Boolean =
    message?.role == ChatRole.USER && triageExamples.any { it.prompt == message.text }

internal fun formatChatText(message: ChatMessage, previous: ChatMessage?, plain: Boolean): AnnotatedString = when {
    plain -> AnnotatedString(message.text)
    message.role == ChatRole.USER && !isTriageExample(message) -> AnnotatedString(message.text)
    isTriageExample(previous) -> formatTriageReply(message.text)
    else -> formatAssistantReply(message.text)
}

internal fun ChatStarter.displayText() =
    if (this in triageExamples) formatAssistantReply(prompt) else AnnotatedString(prompt)

// Some models put the transcription on a new line. Keep its original offsets for selection and copy.
private fun triageLines(text: String): List<String> {
    val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
    val wrapped = lines.size == labels.size + 1 && lines.first().equals(labels.first(), ignoreCase = true)
    if (wrapped && labels.none { lines[1].startsWith(it, ignoreCase = true) }) {
        val start = text.indexOf(lines.first())
        val end = text.indexOf(lines[1], start + lines.first().length) + lines[1].length
        return listOf(text.substring(start, end)) + lines.drop(2)
    }
    return lines
}

private fun matchesFormat(lines: List<String>) = lines.size == labels.size && labels.indices.all { i ->
    lines[i].startsWith(labels[i], ignoreCase = true) && lines[i].length > labels[i].length
}

/** Style the model's explicit answer, never infer urgency from the case or pick among multiple colors. */
private fun formatTriageReply(source: String): AnnotatedString {
    val reply = formatAssistantReply(source)
    val lines = triageLines(reply.text)
    if (!matchesFormat(lines)) return reply
    val styled = AnnotatedString.Builder(reply)
    var offset = 0
    for ((index, label) in labels.withIndex()) {
        val line = lines[index]
        val start = reply.text.indexOf(line, offset)
        offset = start + line.length
        styled.addStyle(SpanStyle(fontWeight = FontWeight.Bold), start, start + label.length)
        if (label == "Gravedad:") {
            val value = line.drop(label.length).trim()
            val style = severityStyle[value.removeSurrounding("[", "]").lowercase()] ?: continue
            styled.addStyle(style.copy(fontWeight = FontWeight.Bold), offset - value.length, offset)
        }
    }
    return styled.toAnnotatedString()
}
