package org.apagar.shared.presentation.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.apagar.shared.domain.model.InferenceBackend
import org.apagar.shared.domain.model.ModelChoice
import org.apagar.shared.domain.model.families
import org.apagar.shared.presentation.LocalInferenceUiState
import org.apagar.shared.presentation.ui.theme.HeroCream
import org.apagar.shared.presentation.ui.theme.HeroDeepBlue
import org.apagar.shared.presentation.ui.theme.HeroInk
import org.apagar.shared.presentation.ui.theme.InkMuted
import org.apagar.shared.presentation.ui.theme.StampRed

@Suppress("FunctionNaming")
@Composable
internal fun ModelChooser(
    state: LocalInferenceUiState,
    actions: LocalInferenceActions,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Box(
                Modifier.matchParentSize().clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClickLabel = "Volver al chat",
                    onClick = onDismiss,
                ),
            )
            Surface(
                modifier = Modifier.safeDrawingPadding().padding(8.dp).widthIn(max = 560.dp).fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = HeroCream,
                contentColor = HeroInk,
            ) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BackArrowButton("Volver al chat", onDismiss)
                        Text(
                            "Modelos locales",
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    HorizontalDivider(color = InkMuted.copy(alpha = 0.2f))
                    ModelChoices(state, actions, onDismiss, Modifier.weight(1f, fill = false))
                }
            }
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun ModelChoices(
    state: LocalInferenceUiState,
    actions: LocalInferenceActions,
    onDismiss: () -> Unit,
    modifier: Modifier,
) {
    val menu = state.modelMenu
    var expandedId by remember { mutableStateOf<String?>(null) }
    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
        Text(
            "Las respuestas se generan en tu dispositivo. Tus preguntas no se envían a un servidor.",
            style = MaterialTheme.typography.bodyMedium,
            color = InkMuted,
        )
        Column(Modifier.selectableGroup()) {
            menu.families().forEach { family ->
                val choice = family.current(state.selectedModelId)
                val selected = choice.id == state.selectedModelId
                val standard = family.standard
                val expanded = expandedId == standard.id
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (choice.enabled) {
                        ModelRow(choice, selected, !state.canSelectModel, Modifier.weight(1f)) {
                            if (!selected) actions.onSelectModel(choice.id)
                            onDismiss()
                        }
                    } else {
                        Box(Modifier.weight(1f)) { UnavailableModelRow(choice) }
                    }
                    if (!expanded) ModelRemoval(choice, state, actions, onDismiss)
                }
                val hasEditions = family.editions.any { it.enabled || it.canDelete }
                if ((standard.backends != null && standard.enabled) || hasEditions) {
                    family.VariantChoices(state, actions, expanded, onDismiss) {
                        expandedId = if (expanded) null else standard.id
                    }
                }
            }
        }
    }
}

@Suppress("FunctionNaming")
@Composable
internal fun ModelRemoval(
    choice: ModelChoice,
    state: LocalInferenceUiState,
    actions: LocalInferenceActions,
    onDismiss: () -> Unit,
) {
    if (state.canDelete(choice.id)) {
        DeleteModelAction(choice) { backend ->
            onDismiss()
            actions.onDeleteModel(choice.id, backend)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Suppress("FunctionNaming")
@Composable
private fun UnavailableModelRow(choice: ModelChoice) {
    var open by remember(choice.id) { mutableStateOf(false) }
    val reason = choice.blockedReason ?: "Este dispositivo no admite el modelo."
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        state = rememberTooltipState(),
        tooltip = {
            PlainTooltip {
                Text("${choice.requirements.firstOrNull() ?: reason}\nPulsa para ver todos los requisitos.")
            }
        },
    ) {
        Row(
            Modifier.fillMaxWidth()
                .clickable(role = Role.Button, onClickLabel = "Ver requisitos de ${choice.displayName}") { open = true }
                .padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ChatIcon(ChatGlyph.INFO, "Requisitos", HeroDeepBlue)
            Column(Modifier.weight(1f)) {
                Text(choice.displayName, color = InkMuted, fontWeight = FontWeight.Bold)
                Text("No disponible: $reason", style = MaterialTheme.typography.bodySmall, color = InkMuted)
            }
        }
    }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(choice.displayName) },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("En este dispositivo", fontWeight = FontWeight.Bold)
                    Text(reason)
                    if (choice.requirements.isNotEmpty()) {
                        Text("Requisitos", fontWeight = FontWeight.Bold)
                        choice.requirements.forEach { Text("• $it") }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { open = false }) { Text("Entendido") } },
        )
    }
}

@Suppress("FunctionNaming")
@Composable
private fun ModelRow(choice: ModelChoice, selected: Boolean, busy: Boolean, modifier: Modifier, onSelect: () -> Unit) {
    val enabled = choice.enabled && !busy
    Row(
        modifier
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onSelect)
            .padding(top = 12.dp, bottom = if (choice.backends == null) 12.dp else 0.dp),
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
private fun DeleteModelAction(choice: ModelChoice, onConfirm: (InferenceBackend?) -> Unit) {
    val downloads = choice.backends?.installed.orEmpty()
    val name = choice.displayName + (downloads.singleOrNull()?.let { " · ${it.backend.runtimeLabel}" } ?: "")
    var confirming by remember(choice.id) { mutableStateOf(false) }
    ChatIconButton(ChatGlyph.DELETE, "Eliminar $name", StampRed) { confirming = true }
    if (confirming) {
        var target by remember(downloads) { mutableStateOf(downloads.singleOrNull()?.backend) }
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("¿Eliminar $name?") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (downloads.size > 1) {
                        Text("Elige la descarga que quieres eliminar. La otra se conservará.")
                        Column(Modifier.selectableGroup()) {
                            downloads.forEach { file ->
                                BackendRow(file.backend.runtimeLabel, file.fileSize(), target == file.backend, true) {
                                    target = file.backend
                                }
                            }
                        }
                    }
                    Text("Para volver a usarlo tendrás que descargarlo de nuevo. El chat se conservará.")
                }
            },
            confirmButton = {
                TextButton(onClick = { onConfirm(target) }, enabled = downloads.isEmpty() || target != null) {
                    Text("Eliminar", color = if (downloads.isEmpty() || target != null) StampRed else InkMuted)
                }
            },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text("Cancelar") } },
        )
    }
}
