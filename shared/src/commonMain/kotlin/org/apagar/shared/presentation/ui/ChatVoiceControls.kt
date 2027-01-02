@file:Suppress("FunctionNaming")

package org.apagar.shared.presentation.ui

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import org.apagar.shared.domain.service.VoiceFile
import org.apagar.shared.domain.service.VoiceLanguage
import org.apagar.shared.presentation.LocalInferenceUiState
import org.apagar.shared.presentation.VoiceAction
import org.apagar.shared.presentation.VoicePhase
import org.apagar.shared.presentation.VoiceState
import org.apagar.shared.presentation.ui.theme.HeroCream
import org.apagar.shared.presentation.ui.theme.HeroDeepBlue
import org.apagar.shared.presentation.ui.theme.StampRed
import org.apagar.shared.presentation.ui.theme.dialogTextButtonColors

@Composable
internal expect fun rememberMicRequest(onResult: (Boolean) -> Unit): () -> Unit

@Composable
internal expect fun rememberVoiceFilePicker(onResult: (VoiceFile) -> Unit): () -> Unit

internal const val VOICE_DOWNLOAD_SIZE = "71 MB"
private const val VOICE_INFO =
    "TinyASR · $VOICE_DOWNLOAD_SIZE. El audio se procesa en este dispositivo y no se guarda."
private const val MIC_HINT = "Toca el clip para transcribir audio o vídeo, o el micrófono para dictar. " +
    "Mantén pulsado el micrófono para cambiar el idioma."

@Composable
internal fun VoiceDraftControls(
    state: LocalInferenceUiState,
    actions: LocalInferenceActions,
    onInstall: () -> Unit,
    input: @Composable () -> Unit,
) {
    val voice = state.voice
    val enabled = state.canEdit && !state.isBusy
    if (voice != null) {
        val pickFile = rememberVoiceFilePicker { actions.onVoice(VoiceAction.Transcribe(it)) }
        ChatIconButton(ChatGlyph.ATTACH, "Transcribir audio o vídeo", enabled = enabled) {
            if (voice.ready) pickFile() else onInstall()
        }
    }
    input()
    if (voice != null) {
        VoiceButton(voice, enabled, actions.onVoice, actions.onVoiceLanguage, onInstall)
    }
}

@Composable
private fun VoiceButton(
    voice: VoiceState,
    enabled: Boolean,
    act: (VoiceAction) -> Unit,
    select: (VoiceLanguage) -> Unit,
    onInstall: () -> Unit,
) {
    var showLanguages by remember(enabled) { mutableStateOf(false) }
    val request = rememberMicRequest { act(if (it) VoiceAction.RECORD else VoiceAction.DENIED) }
    Box(
        Modifier.size(48.dp).combinedClickable(
            enabled = enabled,
            role = Role.Button,
            onLongClickLabel = "Cambiar idioma del dictado",
            onLongClick = { showLanguages = true },
            onClick = { if (voice.ready) request() else onInstall() },
        ),
        contentAlignment = Alignment.Center,
    ) {
        ChatIcon(
            ChatGlyph.MIC,
            "Dictar mensaje: ${voice.language.label}",
            if (enabled) HeroDeepBlue else HeroDeepBlue.copy(alpha = 0.4f),
        )
        DropdownMenu(
            expanded = showLanguages,
            onDismissRequest = { showLanguages = false },
            containerColor = HeroCream,
        ) {
            VoiceLanguage.entries.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.label) },
                    leadingIcon = { RadioButton(selected = option == voice.language, onClick = null) },
                    onClick = { showLanguages = false; select(option) },
                )
            }
        }
    }
}

@Composable
internal fun VoiceInstallPrompt(modelReady: Boolean, dismiss: () -> Unit, install: () -> Unit) {
    if (modelReady) {
        AlertDialog(
            onDismissRequest = dismiss,
            title = { Text("Reconocimiento de voz") },
            text = { Text("$VOICE_INFO\n\nEspañol e inglés. $MIC_HINT") },
            confirmButton = {
                TextButton(onClick = install) { Text("Descargar") }
            },
            dismissButton = { TextButton(onClick = dismiss) { Text("Cancelar") } },
        )
    } else {
        Text(VOICE_INFO, style = MaterialTheme.typography.bodySmall)
        Row {
            TextButton(onClick = dismiss) { Text("Cancelar") }
            TextButton(onClick = install) { Text("Descargar TinyASR") }
        }
    }
}

private val VoiceLanguage.label: String
    get() = when (this) {
        VoiceLanguage.AUTO -> "Detectar y recordar (ES / EN)"
        VoiceLanguage.ES -> "Español"
        VoiceLanguage.EN -> "English"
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
    Text("$VOICE_INFO $MIC_HINT", style = MaterialTheme.typography.bodySmall)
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
        TextButton(enabled = enabled, colors = dialogTextButtonColors(), onClick = { act(VoiceAction.DOWNLOAD) }) {
            Text("Descargar TinyASR")
        }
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
        VoicePhase.TRANSCRIBING -> if (preview.language.isEmpty()) {
            "Detectando idioma… ${preview.seconds} s"
        } else {
            "Transcribiendo audio… ${preview.language.uppercase()} · ${preview.seconds} s"
        }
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
    val label = if (state.transcribing) "Cancelar transcripción" else "Cancelar dictado"
    ChatIconButton(ChatGlyph.DELETE, label, onClick = cancel)
}

@Composable
internal fun VoiceDialog(state: VoiceState, act: (VoiceAction) -> Unit) {
    val cancel = { act(VoiceAction.CANCEL) }
    val downloading = state.phase == VoicePhase.DOWNLOADING
    AlertDialog(
        onDismissRequest = cancel,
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
