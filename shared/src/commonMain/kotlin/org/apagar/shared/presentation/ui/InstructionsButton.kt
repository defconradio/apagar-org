package org.apagar.shared.presentation.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.apagar.shared.domain.model.SystemPrompt
import org.apagar.shared.presentation.ui.theme.HeroCream
import org.apagar.shared.presentation.ui.theme.HeroDeepBlue
import org.apagar.shared.presentation.ui.theme.HeroInk
import org.apagar.shared.presentation.ui.theme.InkMuted

@Suppress("FunctionNaming")
@Composable
internal fun InstructionsButton(current: String, busy: Boolean, onSave: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    IconButton(onClick = { open = true }, enabled = !busy) {
        ChatIcon(ChatGlyph.INSTRUCTIONS, "Instrucciones globales", if (busy) InkMuted else HeroDeepBlue)
    }
    if (!open) return
    var draft by remember(current) { mutableStateOf(current) }
    val valid = SystemPrompt.valid(draft)
    AlertDialog(
        onDismissRequest = { open = false },
        containerColor = HeroCream,
        title = { Text("Instrucciones globales", color = HeroInk) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Se aplican a todos los modelos desde tu próxima pregunta, incluso en chats nuevos.")
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("¿Cómo quieres que responda?") },
                    minLines = 4,
                    maxLines = 8,
                    isError = !valid,
                    supportingText = { Text("${draft.length} / ${SystemPrompt.MAX_LENGTH}") },
                )
                Text(
                    "Se guardan en este dispositivo, no en tu cuenta. No incluyas datos privados.",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkMuted,
                )
                TextButton(onClick = { draft = SystemPrompt.DEFAULT }) { Text("Restablecer instrucciones") }
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid && !busy,
                onClick = {
                    onSave(draft)
                    open = false
                },
            ) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClick = { open = false }) { Text("Cancelar") } },
    )
}
