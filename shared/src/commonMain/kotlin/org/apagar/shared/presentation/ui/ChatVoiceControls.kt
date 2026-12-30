@file:Suppress("FunctionNaming")

package org.apagar.shared.presentation.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import org.apagar.shared.domain.service.VoiceLanguage
import org.apagar.shared.presentation.VoiceAction
import org.apagar.shared.presentation.VoicePhase
import org.apagar.shared.presentation.VoiceState
import org.apagar.shared.presentation.ui.theme.ChatActionBlue
import org.apagar.shared.presentation.ui.theme.HeroCream
import org.apagar.shared.presentation.ui.theme.HeroIceBlue
import org.apagar.shared.presentation.ui.theme.StampRed

@Composable
internal expect fun rememberMicRequest(onResult: (Boolean) -> Unit): () -> Unit

private const val VOICE_INFO = "TinyASR · 68,2 MiB. El audio se procesa en este dispositivo y no se guarda."

@Composable
internal fun VoiceButton(
    voice: VoiceState,
    enabled: Boolean,
    act: (VoiceAction) -> Unit,
    select: (VoiceLanguage) -> Unit,
) {
    var confirm by remember { mutableStateOf(false) }
    val request = rememberMicRequest { act(if (it) VoiceAction.RECORD else VoiceAction.DENIED) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (voice.ready) VoiceLanguagePicker(voice.language, enabled, select)
        ChatIconButton(ChatGlyph.MIC, "Dictar mensaje", enabled = enabled) {
            if (voice.ready) request() else confirm = true
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            containerColor = HeroCream,
            title = { Text("Reconocimiento de voz") },
            text = { Text("$VOICE_INFO\n\nEspañol e inglés. Tras la descarga, toca el micrófono para dictar.") },
            confirmButton = {
                TextButton(onClick = { confirm = false; act(VoiceAction.DOWNLOAD) }) { Text("Descargar") }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancelar") } },
        )
    }
}

private val VoiceLanguage.label: String
    get() = when (this) {
        VoiceLanguage.AUTO -> "Automático (ES / EN)"
        VoiceLanguage.ES -> "Español"
        VoiceLanguage.EN -> "English"
    }

@Composable
private fun VoiceLanguagePicker(language: VoiceLanguage, enabled: Boolean, select: (VoiceLanguage) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(
        Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .semantics { contentDescription = "Idioma del dictado: ${language.label}" }
            .clickable(enabled = enabled, role = Role.Button) { open = true },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier.background(HeroIceBlue, CircleShape).padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (language == VoiceLanguage.AUTO) "Auto" else language.code.uppercase(),
                color = ChatActionBlue,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
            )
            DropdownChevronIcon(Modifier.padding(start = 3.dp).size(14.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = HeroCream) {
            VoiceLanguage.entries.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.label) },
                    leadingIcon = { RadioButton(selected = option == language, onClick = null) },
                    onClick = { open = false; select(option) },
                )
            }
        }
    }
}

@Composable
internal fun VoiceOptions(
    voice: VoiceState,
    selected: VoiceLanguage,
    enabled: Boolean,
    select: (VoiceLanguage) -> Unit,
    act: (VoiceAction) -> Unit,
) {
    var confirming by remember { mutableStateOf(false) }
    Text("Reconocimiento de voz", style = MaterialTheme.typography.titleSmall)
    Text(VOICE_INFO, style = MaterialTheme.typography.bodySmall)
    Column(Modifier.selectableGroup()) {
        VoiceLanguage.entries.forEach { language ->
            Row(
                Modifier.fillMaxWidth().selectable(selected == language, enabled, Role.RadioButton) {
                    select(language)
                }.padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected == language, onClick = null, enabled = enabled)
                Text(language.label, Modifier.padding(start = 12.dp))
            }
        }
    }
    if (voice.ready) {
        TextButton(enabled = enabled, onClick = { confirming = true }) { Text("Eliminar TinyASR", color = StampRed) }
    } else {
        TextButton(enabled = enabled, onClick = { act(VoiceAction.DOWNLOAD) }) { Text("Descargar TinyASR") }
    }
    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("¿Eliminar los archivos de voz?") },
            confirmButton = {
                TextButton(onClick = { confirming = false; act(VoiceAction.DELETE) }) { Text("Eliminar") }
            },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
internal fun RowScope.VoiceRecording(state: VoiceState, draft: String, act: (VoiceAction) -> Unit) {
    val currentAction by rememberUpdatedState(act)
    val cancel = { currentAction(VoiceAction.CANCEL) }
    val preview = state.preview
    val title = when (state.phase) {
        VoicePhase.STARTING -> "Abriendo micrófono…"
        VoicePhase.LISTENING -> "Escuchando… ${preview.language.uppercase()} · ${preview.seconds} s"
        else -> "Transcribiendo…"
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { cancel() }
    DisposableEffect(Unit) { onDispose { cancel() } }
    Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
        Text(title, color = StampRed, style = MaterialTheme.typography.labelMedium)
        val scroll = rememberScrollState()
        LaunchedEffect(scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
        Text(
            "$draft ${preview.text}".trim(),
            Modifier.heightIn(max = 112.dp).verticalScroll(scroll),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
    ChatIconButton(ChatGlyph.DELETE, "Cancelar dictado", onClick = cancel)
}

@Composable
internal fun VoiceDialog(state: VoiceState, act: (VoiceAction) -> Unit) {
    val cancel = { act(VoiceAction.CANCEL) }
    val downloading = state.phase == VoicePhase.DOWNLOADING
    AlertDialog(
        onDismissRequest = cancel,
        containerColor = HeroCream,
        title = { Text(if (downloading) "Descargando TinyASR" else "Eliminando TinyASR") },
        text = {
            Column {
                if (downloading) {
                    LinearProgressIndicator(progress = { state.progress / 100f }, modifier = Modifier.fillMaxWidth())
                    Text("${state.progress} %")
                } else {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
        },
        confirmButton = { TextButton(onClick = cancel) { Text("Cancelar") } },
    )
}
