@file:Suppress("FunctionNaming")

package org.apagar.shared.presentation.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import org.apagar.shared.domain.service.VoiceLanguage
import org.apagar.shared.presentation.VoiceAction
import org.apagar.shared.presentation.VoicePhase
import org.apagar.shared.presentation.VoiceState
import org.apagar.shared.presentation.ui.theme.HeroCream
import org.apagar.shared.presentation.ui.theme.StampRed

@Composable
internal expect fun rememberMicRequest(onResult: (Boolean) -> Unit): () -> Unit

private const val VOICE_INFO = "TinyASR · 68,2 MiB. El audio se procesa en este dispositivo y no se guarda."

@Composable
internal fun VoiceButton(voice: VoiceState, enabled: Boolean, act: (VoiceAction) -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    val request = rememberMicRequest { act(if (it) VoiceAction.RECORD else VoiceAction.DENIED) }
    ChatIconButton(ChatGlyph.MIC, "Dictar mensaje", enabled = enabled) {
        if (voice.ready) request() else confirm = true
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
            val label = when (language) {
                VoiceLanguage.AUTO -> "Automático (ES / EN)"
                VoiceLanguage.ES -> "Español"
                VoiceLanguage.EN -> "English"
            }
            Row(
                Modifier.fillMaxWidth().selectable(selected == language, enabled, Role.RadioButton) {
                    select(language)
                }.padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected == language, onClick = null, enabled = enabled)
                Text(label, Modifier.padding(start = 12.dp))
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
