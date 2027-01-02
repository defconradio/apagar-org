package org.apagar.shared.presentation.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.TextFieldValue
import org.apagar.shared.presentation.ChatMessage
import org.apagar.shared.presentation.ChatRole
import org.apagar.shared.presentation.ui.theme.ChatActionBlue
import org.apagar.shared.presentation.ui.theme.appTextFieldColors

@Suppress("FunctionNaming", "DEPRECATION")
@Composable
internal fun ChatTranscriptButton(messages: List<ChatMessage>) {
    var transcript by remember { mutableStateOf<TextFieldValue?>(null) }
    ChatIconButton(
        glyph = ChatGlyph.COPY,
        label = "Seleccionar y copiar chat",
        tint = ChatActionBlue,
        enabled = messages.isNotEmpty(),
    ) {
        // Snapshot on open so streaming cannot move the user's selection.
        val text = messages.filter { it.text.isNotBlank() }.joinToString("\n\n") {
            val speaker = if (it.role == ChatRole.USER) "Tú" else it.modelName ?: "AI local"
            "$speaker:\n${it.text}"
        }
        transcript = TextFieldValue(text)
    }
    val value = transcript ?: return
    val clipboard = LocalClipboardManager.current
    val selection = value.selection
    AlertDialog(
        onDismissRequest = { transcript = null },
        title = { Text("Copiar conversación") },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { transcript = value.copy(selection = it.selection) },
                modifier = Modifier.fillMaxWidth(),
                readOnly = true,
                colors = appTextFieldColors(),
                minLines = 4,
                maxLines = 12,
                label = { Text("Texto original") },
            )
        },
        confirmButton = {
            TextButton(onClick = {
                val text = if (selection.collapsed) value.text else value.text.substring(selection.min, selection.max)
                clipboard.setText(AnnotatedString(text))
                transcript = null
            }) {
                Text(if (selection.collapsed) "Copiar todo" else "Copiar selección")
            }
        },
        dismissButton = { TextButton(onClick = { transcript = null }) { Text("Cerrar") } },
    )
}
