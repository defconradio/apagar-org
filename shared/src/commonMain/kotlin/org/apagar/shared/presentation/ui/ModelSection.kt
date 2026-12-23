package org.apagar.shared.presentation.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.apagar.shared.domain.model.EngineAvailability
import org.apagar.shared.presentation.LocalInferenceUiState
import org.apagar.shared.presentation.ui.theme.HeroCream
import org.apagar.shared.presentation.ui.theme.HeroDeepBlue
import org.apagar.shared.presentation.ui.theme.HeroInk
import org.apagar.shared.presentation.ui.theme.InkMuted
import kotlin.math.roundToInt

@Suppress("FunctionNaming")
@Composable
internal fun ModelHeader(
    state: LocalInferenceUiState,
    actions: LocalInferenceActions,
    showMetrics: Boolean,
    onMetricsChange: (Boolean) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BackArrowButton("Volver desde el chat", actions.onBack)
        Column(
            modifier = Modifier.weight(1f)
                .clickable(enabled = !state.modelMenu.isEmpty, onClickLabel = "Ver modelos") { open = true }
                .padding(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = state.activeModelName ?: "Modelos locales",
                    modifier = Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!state.modelMenu.isEmpty) DropdownChevronIcon(Modifier.size(18.dp))
            }
            if (state.canChat) {
                Text(
                    if (state.isPreparing) "Preparando modelo…" else "En tu dispositivo",
                    style = MaterialTheme.typography.labelMedium,
                    color = HeroDeepBlue,
                )
            }
        }
        state.systemPrompt?.let { InstructionsButton(it, state.isBusy, actions.onSaveInstructions) }
        if (state.messages.isNotEmpty()) {
            ChatIconButton(ChatGlyph.NEW_CHAT, "Nuevo chat", onClick = actions.onClear)
        }
    }
    if (open) {
        ModelChooser(state, actions, showMetrics, onMetricsChange, onDismiss = { open = false })
    }
}

@Suppress("FunctionNaming")
@Composable
internal fun ModelSetup(
    state: LocalInferenceUiState,
    onDownload: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val downloading = state.isDownloading || state.support.availability == EngineAvailability.DOWNLOADING
    Column(
        modifier = modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        if (state.messages.isEmpty()) SparkleIcon(size = 36.dp, tint = HeroDeepBlue)
        val label = when {
            state.isSwitching -> "Cambiando de modelo…"
            state.isDownloading && state.canDelete -> "Eliminando modelo…"
            downloading -> "Descargando modelo…"
            state.support.canDownload -> "Descarga el modelo para empezar"
            else -> state.support.summary
        }
        Text(label, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        if (downloading && !state.canDelete) {
            DownloadProgress(state.downloadProgress)
        } else if (state.canDownload) {
            Text(state.support.summary, color = InkMuted, textAlign = TextAlign.Center)
            FilledIconButton(
                onClick = onDownload,
                modifier = Modifier.size(48.dp),
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = HeroInk, contentColor = HeroCream),
            ) { ChatIcon(ChatGlyph.DOWNLOAD, "Descargar modelo") }
        }
    }
}

@Suppress("FunctionNaming", "MagicNumber")
@Composable
private fun DownloadProgress(progress: Float?) {
    if (progress == null) {
        LinearProgressIndicator(color = HeroDeepBlue)
    } else {
        val fraction = progress.coerceIn(0f, 1f)
        LinearProgressIndicator(progress = { fraction }, color = HeroDeepBlue)
        Text("${(fraction * 100).roundToInt()} %", color = InkMuted)
    }
}
