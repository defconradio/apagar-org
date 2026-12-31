package org.apagar.shared.presentation.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.apagar.shared.domain.model.EngineAvailability
import org.apagar.shared.domain.model.InferenceBackend
import org.apagar.shared.domain.model.LocalModelCatalogue
import org.apagar.shared.presentation.LocalInferenceUiState
import org.apagar.shared.presentation.ModelLoadState
import org.apagar.shared.presentation.ui.theme.ChatActionBlue
import org.apagar.shared.presentation.ui.theme.HeroCream
import org.apagar.shared.presentation.ui.theme.HeroDeepBlue
import org.apagar.shared.presentation.ui.theme.HeroInk
import org.apagar.shared.presentation.ui.theme.InkMuted
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.delay

@Suppress("FunctionNaming")
@Composable
internal fun ModelHeader(
    state: LocalInferenceUiState,
    actions: LocalInferenceActions,
    showMetrics: Boolean,
    onMetricsChange: (Boolean) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val thinking = state.modelMenu.thinking
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BackArrowButton("Volver desde el chat", actions.onBack)
        Column(
            modifier = Modifier.weight(1f, fill = thinking == null)
                .clickable(enabled = !state.modelMenu.isEmpty, onClickLabel = "Ver modelos") { open = true }
                .padding(horizontal = if (thinking == null) 12.dp else 8.dp, vertical = 12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = state.modelMenu.effective?.edition?.let { LocalModelCatalogue.byId(it.baseId)?.displayName }
                        ?: state.activeModelName ?: "Modelos locales",
                    modifier = Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!state.modelMenu.isEmpty) DropdownChevronIcon(Modifier.size(18.dp))
            }
            when {
                state.isSwitching -> TimedModelStatus("Cambiando de modelo…", state.activeModelName)
                state.canChat -> Text(
                    state.modelStatus,
                    style = MaterialTheme.typography.labelMedium,
                    color = HeroDeepBlue,
                )
            }
        }
        if (thinking != null) {
            ThinkingSwitch(thinking, !state.isBusy && !state.isPreparing, actions.onThinkingChange)
        }
    }
    ModelLoadStrip(state)
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ChatIconButton(
            ChatGlyph.NEW_CHAT, "Nuevo chat", ChatActionBlue,
            enabled = state.messages.isNotEmpty() && state.voice?.recording != true,
            onClick = actions.onClear,
        )
        ChatSettingsButton(state, actions, showMetrics, onMetricsChange)
        ChatTranscriptButton(state.messages)
    }
    if (open) ModelChooser(state, actions, onDismiss = { open = false })
}

private val LocalInferenceUiState.modelStatus: String
    get() {
        val edition = modelMenu.effective?.edition
        return when {
            edition != null -> "Abliterated · ${edition.runtime}"
            support.backend == InferenceBackend.LLAMA_CPU -> "CPU · llama.cpp"
            modelMenu.effectiveId == LocalModelCatalogue.MEDGEMMA_2_E4B.id -> "Investigación · No es consejo médico"
            else -> "En tu dispositivo"
        }
    }

@Suppress("FunctionNaming")
@Composable
private fun ThinkingSwitch(checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    val width = LocalWindowInfo.current.containerSize.width
    val compact = with(LocalDensity.current) { width.toDp() < 380.dp }
    val modifier = Modifier.heightIn(min = 48.dp).toggleable(
        value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange,
    ).padding(horizontal = 4.dp)
    val content: @Composable () -> Unit = {
        Text(
            "Thinking",
            style = MaterialTheme.typography.labelMedium,
            color = if (enabled && checked) ChatActionBlue else InkMuted,
        )
        Switch(
            checked = checked,
            onCheckedChange = null,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedTrackColor = ChatActionBlue,
                checkedThumbColor = HeroCream,
                uncheckedTrackColor = HeroCream,
                uncheckedThumbColor = InkMuted,
                uncheckedBorderColor = InkMuted,
            ),
        )
    }
    if (compact) {
        Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) { content() }
    } else {
        Row(modifier, Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { content() }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun TimedModelStatus(label: String, modelName: String?) {
    var elapsed by remember(label, modelName) { mutableLongStateOf(0L) }
    LaunchedEffect(label, modelName) {
        val started = TimeSource.Monotonic.markNow()
        while (true) {
            delay(1.seconds)
            elapsed = started.elapsedNow().inWholeSeconds
        }
    }
    Text(
        text = "$label $elapsed s",
        style = MaterialTheme.typography.labelMedium,
        color = ChatActionBlue,
    )
}

@Suppress("FunctionNaming")
@Composable
private fun ModelLoadStrip(state: LocalInferenceUiState) {
    // Reserve the strip even when idle so the feed below does not jump when loading starts.
    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(6.dp)) {
        if (state.isSwitching) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ChatActionBlue, RoundedCornerShape(3.dp))
                    .padding(horizontal = 2.dp, vertical = 1.dp),
                color = HeroCream,
                trackColor = ChatActionBlue,
            )
        }
    }
}

@Suppress("FunctionNaming")
@Composable
internal fun ModelSetup(
    state: LocalInferenceUiState,
    actions: LocalInferenceActions,
    modifier: Modifier = Modifier,
) {
    val downloading = state.isDownloading || state.support.availability == EngineAvailability.DOWNLOADING
    Column(
        modifier = modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        if (state.messages.isEmpty()) SparkleIcon(size = 36.dp, tint = HeroDeepBlue)
        val label = setupLabel(state, downloading)
        Text(label, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        when {
            state.modelLoad == ModelLoadState.FAILED && !state.isBusy ->
                TextButton(onClick = actions.onRetryModel) { Text("Reintentar carga") }
            downloading && !state.hasDownloadedModel -> DownloadProgress(state.downloadProgress)
            state.canDownload -> ModelDownloadControls(state, actions.onDownloadModel)
        }
    }
}

@Suppress("FunctionNaming", "MagicNumber")
@Composable
internal fun VoiceInstallProgress(progress: Int?, onCancel: () -> Unit) {
    val installing = progress != null
    Text(
        if (installing) "Instalando TinyASR…" else "TinyASR · Esperando al modelo",
        style = MaterialTheme.typography.titleMedium,
        color = if (installing) HeroInk else InkMuted,
    )
    DownloadProgress((progress ?: 0) / 100f)
    if (installing) TextButton(onClick = onCancel) { Text("Cancelar instalación de voz") }
}

@Suppress("FunctionNaming")
@Composable
private fun ModelDownloadControls(state: LocalInferenceUiState, onDownload: (Boolean) -> Unit) {
    val offerVoice = state.voice?.ready == false
    var includeVoice by remember(state.modelMenu.effectiveId, offerVoice) { mutableStateOf(false) }
    Text(state.support.summary, color = InkMuted, textAlign = TextAlign.Center)
    if (state.modelMenu.effectiveId == LocalModelCatalogue.MEDGEMMA_2_E4B.id) MedGemmaNotice()
    if (offerVoice) {
        Row(
            Modifier.toggleable(includeVoice, role = Role.Checkbox) { includeVoice = it }.padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Checkbox(
                checked = includeVoice,
                onCheckedChange = null,
                colors = CheckboxDefaults.colors(checkedColor = HeroDeepBlue, uncheckedColor = InkMuted),
            )
            Column {
                Text("Incluir dictado por voz", style = MaterialTheme.typography.bodyMedium)
                Text(
                    "Español e inglés · +$VOICE_DOWNLOAD_SIZE",
                    color = InkMuted,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
    FilledIconButton(
        onClick = { onDownload(includeVoice) },
        modifier = Modifier.size(48.dp),
        colors = IconButtonDefaults.filledIconButtonColors(containerColor = HeroInk, contentColor = HeroCream),
    ) { ChatIcon(ChatGlyph.DOWNLOAD, "Descargar modelo") }
}

@Suppress("FunctionNaming")
@Composable
internal fun MedGemmaNotice() {
    val uriHandler = LocalUriHandler.current
    val open = LocalOpenExternalUrl.current ?: { url: String -> uriHandler.openUri(url) }
    Text(
        "Solo para investigación. Al descargar aceptas las condiciones HAI-DEF y su sección 3.2.",
        modifier = Modifier.clickable(onClickLabel = "Ver condiciones HAI-DEF") {
            open("https://developers.google.com/health-ai-developer-foundations/terms")
        },
        style = MaterialTheme.typography.bodySmall,
        color = HeroDeepBlue,
        textAlign = TextAlign.Center,
    )
}

private fun setupLabel(state: LocalInferenceUiState, downloading: Boolean) = when {
    state.isSwitching -> "Cambiando de modelo…"
    state.isDeleting -> "Eliminando modelo…"
    downloading -> "Descargando modelo…"
    state.modelLoad == ModelLoadState.FAILED -> "No se pudo cargar el modelo en memoria."
    state.support.canDownload -> "Descarga el modelo para empezar"
    else -> state.support.summary
}

@Suppress("FunctionNaming", "MagicNumber")
@Composable
internal fun DownloadProgress(progress: Float?) {
    if (progress == null) {
        LinearProgressIndicator(color = HeroDeepBlue)
    } else {
        val fraction = progress.coerceIn(0f, 1f)
        LinearProgressIndicator(progress = { fraction }, color = HeroDeepBlue)
        Text("${(fraction * 100).roundToInt()} %", color = InkMuted)
    }
}
