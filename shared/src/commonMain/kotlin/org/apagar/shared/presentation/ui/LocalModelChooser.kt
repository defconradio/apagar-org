package org.apagar.shared.presentation.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.apagar.shared.domain.model.ModelChoice
import org.apagar.shared.presentation.LocalInferenceUiState
import org.apagar.shared.presentation.ui.theme.HeroCream
import org.apagar.shared.presentation.ui.theme.HeroDeepBlue
import org.apagar.shared.presentation.ui.theme.HeroInk
import org.apagar.shared.presentation.ui.theme.InkMuted
import org.apagar.shared.presentation.ui.theme.StampRed

@OptIn(ExperimentalMaterial3Api::class)
@Suppress("FunctionNaming")
@Composable
internal fun ModelChooser(
    state: LocalInferenceUiState,
    actions: LocalInferenceActions,
    showMetrics: Boolean,
    onMetricsChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val menu = state.modelMenu
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = HeroCream, contentColor = HeroInk) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BackArrowButton("Volver al chat", onDismiss)
                Text("Modelos locales", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
            Text(
                "Las respuestas se generan en tu dispositivo. Tus preguntas no se envían a un servidor.",
                style = MaterialTheme.typography.bodyMedium,
                color = InkMuted,
            )
            Column(Modifier.selectableGroup()) {
                menu.choices.forEach { choice ->
                    ModelRow(choice, selected = choice.id == menu.effectiveId, busy = state.isBusy) {
                        if (choice.id != menu.effectiveId) actions.onSelectModel(choice.id)
                        onDismiss()
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().toggleable(showMetrics, role = Role.Switch, onValueChange = onMetricsChange),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Mostrar estadísticas (tok/s)", modifier = Modifier.weight(1f))
                Switch(checked = showMetrics, onCheckedChange = null)
            }
            if (state.canDelete && !state.isBusy) {
                DeleteModelAction(state.activeModelName.orEmpty()) {
                    onDismiss()
                    actions.onDeleteModel()
                }
            }
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun ModelRow(choice: ModelChoice, selected: Boolean, busy: Boolean, onSelect: () -> Unit) {
    val enabled = choice.enabled && !busy
    Row(
        Modifier.fillMaxWidth()
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onSelect)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        RadioButton(
            selected = selected,
            enabled = enabled,
            onClick = null,
            colors = RadioButtonDefaults.colors(selectedColor = HeroDeepBlue, unselectedColor = InkMuted),
        )
        Column(Modifier.weight(1f)) {
            Text(choice.displayName, color = if (enabled) HeroInk else InkMuted, fontWeight = FontWeight.Bold)
            Text(
                choice.blockedReason?.let { "No disponible: $it" } ?: choice.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = InkMuted,
            )
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun DeleteModelAction(name: String, onConfirm: () -> Unit) {
    var confirming by remember(name) { mutableStateOf(false) }
    TextButton(onClick = { confirming = true }) { Text("Eliminar $name", color = StampRed) }
    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("¿Eliminar $name?") },
            text = { Text("Para volver a usarlo tendrás que descargarlo de nuevo. El chat se conservará.") },
            confirmButton = { TextButton(onClick = onConfirm) { Text("Eliminar", color = StampRed) } },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text("Cancelar") } },
        )
    }
}
