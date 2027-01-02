package org.apagar.shared.presentation.ui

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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import org.apagar.shared.domain.model.CpuSettings
import org.apagar.shared.domain.service.ConversationContext
import org.apagar.shared.domain.usecase.PrepareLocalInferenceUseCase
import org.apagar.shared.presentation.LocalInferenceUiState
import org.apagar.shared.presentation.VoiceAction
import org.apagar.shared.presentation.VoicePhase
import org.apagar.shared.presentation.ui.theme.ChatActionBlue
import org.apagar.shared.presentation.ui.theme.HeroInk
import org.apagar.shared.presentation.ui.theme.InkMuted
import org.apagar.shared.presentation.ui.theme.appTextFieldColors
import org.apagar.shared.presentation.ui.theme.dialogTextButtonColors

@Suppress("FunctionNaming")
@Composable
internal fun ChatSettingsButton(
    state: LocalInferenceUiState,
    actions: LocalInferenceActions,
    showMetrics: Boolean,
    onMetricsChange: (Boolean) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    ChatIconButton(
        ChatGlyph.SETTINGS, "Ajustes del chat", tint = ChatActionBlue, enabled = state.voice?.recording != true,
    ) { open = true }
    if (!open) return
    val settings = state.modelMenu.cpuSettings
    val busy = state.isBusy || state.isPreparing
    var choice by remember(settings) { mutableStateOf(settings?.requested ?: 0) }
    var stats by remember { mutableStateOf(showMetrics) }
    var draft by remember { mutableStateOf(state.globalPrompt) }
    var historyLimit by remember { mutableStateOf(state.historyLimit) }
    var language by remember { mutableStateOf(state.voice?.language) }
    val tooLong = PrepareLocalInferenceUseCase.estimateTokens(draft.trim() + "\n\n") >=
        PrepareLocalInferenceUseCase.DEFAULT_TOKEN_BUDGET
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text("Ajustes del chat") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                GlobalPromptField(draft, tooLong) { draft = it }
                historyLimit?.let { limit ->
                    ContextOptions(limit, enabled = !state.isRunning) { historyLimit = it }
                }
                actions.downloads?.let { ModelDownloadsSetting(it, state) }
                state.voice?.let { voice ->
                    if (voice.phase == VoicePhase.DOWNLOADING) {
                        VoiceInstallProgress(voice.progress) { actions.onVoice(VoiceAction.CANCEL) }
                    } else {
                        VoiceOptions(voice, language ?: voice.language, !busy, { language = it }, actions.onVoice)
                    }
                }
                Row(
                    Modifier.fillMaxWidth().toggleable(stats, role = Role.Switch) { stats = it },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Mostrar estadísticas (tok/s)", Modifier.weight(1f))
                    Switch(stats, onCheckedChange = null)
                }
                if (settings != null) {
                    CpuOptions(settings, busy, choice) { choice = it }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !tooLong, colors = dialogTextButtonColors(), onClick = {
                actions.onSaveSettings(draft, settings?.let { choice }, language, historyLimit)
                onMetricsChange(stats)
                open = false
            }) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClick = { open = false }) { Text("Cancelar") } },
    )
}

@Suppress("FunctionNaming")
@Composable
private fun ContextOptions(limit: Int, enabled: Boolean, onChange: (Int) -> Unit) {
    val options = ConversationContext.OPTIONS
    Text("Contexto del chat", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleSmall)
    Text(
        "1 par = tu pregunta y la respuesta de la IA. 0 desactiva el contexto previo.",
        style = MaterialTheme.typography.bodySmall,
        color = InkMuted,
    )
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        val colors = SegmentedButtonDefaults.colors(
            disabledActiveContentColor = InkMuted,
            disabledInactiveContentColor = InkMuted,
        )
        for (count in options) {
            val selected = limit == count
            SegmentedButton(
                selected = selected,
                onClick = { onChange(count) },
                shape = SegmentedButtonDefaults.itemShape(count, options.count()),
                enabled = enabled,
                colors = colors,
                icon = {},
            ) { Text(count.toString(), fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal) }
        }
    }
    Text(
        if (limit == 0) "La IA no usará mensajes anteriores. El chat seguirá visible."
        else "Se usan los pares más recientes, hasta ${ConversationContext.MAX_HISTORY_TOKENS} tokens aprox.",
        modifier = Modifier.padding(bottom = 12.dp),
        style = MaterialTheme.typography.bodySmall,
        color = InkMuted,
    )
}

@Suppress("FunctionNaming")
@Composable
private fun GlobalPromptField(draft: String, tooLong: Boolean, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = draft,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text("Prompt global") },
        placeholder = { Text("Escribe tus instrucciones…") },
        colors = appTextFieldColors(),
        minLines = 4,
        maxLines = 8,
        isError = tooLong,
        supportingText = {
            Text(
                if (tooLong) "Acorta el prompt para dejar espacio para tu pregunta."
                else "Para todos los modelos en este dispositivo. Déjalo vacío para desactivarlo.",
            )
        },
    )
}

@Suppress("FunctionNaming")
@Composable
private fun CpuOptions(
    settings: CpuSettings,
    busy: Boolean,
    choice: Int,
    onChoice: (Int) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    fun label(count: Int) = when (count) {
        0 -> "Automático (${if (settings.sharedMemory) settings.automatic else 1})"
        1 -> "1 hilo"
        else -> "$count hilos"
    }
    TextButton(onClick = { expanded = !expanded }) { Text("CPU · ${label(choice)}") }
    if (!expanded) return
    Text(
        when {
            !settings.sharedMemory -> "Solo 1 hilo: el navegador no permite memoria compartida en esta página."
            settings.available == 1 -> "Solo hay 1 hilo disponible."
            busy -> "Espera a que termine la operación para cambiar los hilos."
            else -> "${settings.available} hilos detectados. Cambiarlos vuelve a cargar el modelo."
        },
        style = MaterialTheme.typography.bodySmall,
        color = InkMuted,
    )
    Column(Modifier.selectableGroup()) {
        for (count in 0..CpuSettings.MAX_THREADS) {
            val enabled = !busy && settings.supports(count)
            Row(
                Modifier.fillMaxWidth()
                    .selectable(choice == count, enabled, Role.RadioButton) { onChoice(count) }
                    .padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(choice == count, onClick = null, enabled = enabled)
                Text(label(count), Modifier.padding(start = 12.dp), color = if (enabled) HeroInk else InkMuted)
            }
        }
    }
}
