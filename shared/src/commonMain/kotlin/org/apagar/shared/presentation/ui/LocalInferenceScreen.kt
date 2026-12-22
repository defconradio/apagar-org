package org.apagar.shared.presentation.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.apagar.shared.domain.model.DeviceSupport
import org.apagar.shared.domain.model.EngineAvailability
import org.apagar.shared.domain.model.InferenceBackend
import org.apagar.shared.domain.model.InferenceMetrics
import org.apagar.shared.presentation.LocalInferenceUiState
import org.apagar.shared.presentation.ui.theme.DiscountGreen
import org.apagar.shared.presentation.ui.theme.HeroCream
import org.apagar.shared.presentation.ui.theme.HeroDeepBlue
import org.apagar.shared.presentation.ui.theme.HeroIceBlue
import org.apagar.shared.presentation.ui.theme.HeroInk
import org.apagar.shared.presentation.ui.theme.InkMuted
import org.apagar.shared.presentation.ui.theme.PaperVariant
import org.apagar.shared.presentation.ui.theme.StampRed
import kotlin.math.roundToInt

private const val MOBILE_BREAKPOINT_DP = 600
private const val CHAT_MAX_WIDTH_DP = 720
private const val SHELL_CORNER_DP = 16
private const val HEADER_BADGE_SIZE_DP = 36
private const val HEADER_ICON_SIZE_DP = 18
private const val STATUS_DOT_SIZE_DP = 8
private const val DIVIDER_ALPHA = 0.16f
private const val PERCENT_SCALE = 100
private const val METRICS_STRIP_ALPHA = 0.55f

/** Callbacks for [LocalInferenceScreen]. */
@Immutable
data class LocalInferenceActions(
    val onPromptChange: (String) -> Unit,
    val onRun: () -> Unit,
    val onSelectStarter: (String) -> Unit,
    val onStop: () -> Unit,
    val onClear: () -> Unit,
    val onDownloadModel: () -> Unit,
    val onDeleteModel: () -> Unit,
    val onDismissNotice: () -> Unit,
    val onSelectModel: (String) -> Unit,
)

/**
 * Framed on-device AI chat workspace. Sits on the app's blue canvas as a crisp [HeroCream] card
 * with a compact status header, scrollable chat bubbles, starter prompt suggestions, and a docked
 * composer bar.
 */
@Suppress("FunctionNaming")
@Composable
fun LocalInferenceScreen(
    uiState: LocalInferenceUiState,
    actions: LocalInferenceActions,
    modifier: Modifier = Modifier,
) {
    val isModelReady = uiState.support.availability == EngineAvailability.AVAILABLE
    val showStatusBanner = !isModelReady || uiState.isDownloading

    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        val isMobile = maxWidth < MOBILE_BREAKPOINT_DP.dp
        val verticalPadding = if (isMobile) 8.dp else 16.dp

        Surface(
            modifier = Modifier
                .widthIn(max = CHAT_MAX_WIDTH_DP.dp)
                .fillMaxSize()
                .padding(vertical = verticalPadding),
            shape = RoundedCornerShape(SHELL_CORNER_DP.dp),
            color = HeroCream,
            border = BorderStroke(2.dp, HeroInk),
            shadowElevation = 2.dp,
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                ChatHeader(
                    availability = uiState.support.availability,
                    backend = uiState.support.backend,
                    hasMessages = uiState.messages.isNotEmpty(),
                    onClear = actions.onClear,
                )
                HorizontalDivider(color = HeroInk.copy(alpha = DIVIDER_ALPHA))
                ModelStatusSection(
                    uiState = uiState,
                    showStatusBanner = showStatusBanner,
                    onDownloadModel = actions.onDownloadModel,
                    onDeleteModel = actions.onDeleteModel,
                )
                ModelPickerSection(
                    models = uiState.availableModels,
                    selectedModelId = uiState.selectedModelId,
                    enabled = !uiState.isRunning,
                    onSelectModel = actions.onSelectModel,
                )
                ConversationBody(
                    uiState = uiState,
                    isModelReady = isModelReady,
                    actions = actions,
                    modifier = Modifier.weight(1f),
                )
                HorizontalDivider(color = HeroInk.copy(alpha = DIVIDER_ALPHA))
                ChatComposer(
                    uiState = uiState,
                    isModelReady = isModelReady,
                    onPromptChange = actions.onPromptChange,
                    onSend = actions.onRun,
                    onStop = actions.onStop,
                )
            }
        }
    }
}

/**
 * The scrolling conversation, with the notice and the live metrics strip underneath it.
 *
 * It is a separate composable so the screen function stays within the length the linter allows.
 */
@Suppress("FunctionNaming")
@Composable
private fun ConversationBody(
    uiState: LocalInferenceUiState,
    isModelReady: Boolean,
    actions: LocalInferenceActions,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        ChatMessageFeed(
            messages = uiState.messages,
            isModelReady = isModelReady,
            onSelectStarter = actions.onSelectStarter,
            modifier = Modifier.weight(1f),
        )
        uiState.notice?.let { message ->
            NoticeBanner(message = message, onDismiss = actions.onDismissNotice)
        }
        uiState.liveMetrics?.let { metrics ->
            LiveMetricsStrip(metrics = metrics, isRunning = uiState.isRunning)
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun ModelStatusSection(
    uiState: LocalInferenceUiState,
    showStatusBanner: Boolean,
    onDownloadModel: () -> Unit,
    onDeleteModel: () -> Unit,
) {
    if (showStatusBanner) {
        ModelStatusBanner(
            support = uiState.support,
            isDownloading = uiState.isDownloading,
            downloadProgress = uiState.downloadProgress,
            onDownloadModel = onDownloadModel,
            onDeleteModel = onDeleteModel,
        )
        HorizontalDivider(color = HeroInk.copy(alpha = DIVIDER_ALPHA))
    }
}

@Suppress("FunctionNaming")
@Composable
private fun LiveMetricsStrip(
    metrics: InferenceMetrics,
    isRunning: Boolean,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = HeroIceBlue.copy(alpha = METRICS_STRIP_ALPHA),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (isRunning) "GENERANDO" else "COMPLETADO",
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = HeroDeepBlue,
            )
            Text(
                text = metrics.describe(),
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = HeroInk,
            )
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun ChatHeader(
    availability: EngineAvailability,
    backend: InferenceBackend,
    hasMessages: Boolean,
    onClear: () -> Unit,
) {
    val (dotColor, statusText) = statusVisuals(availability)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(
            modifier = Modifier.size(HEADER_BADGE_SIZE_DP.dp),
            shape = CircleShape,
            color = HeroIceBlue,
            border = BorderStroke(1.5.dp, HeroInk),
        ) {
            Box(contentAlignment = Alignment.Center) {
                SparkleIcon(size = HEADER_ICON_SIZE_DP.dp, tint = HeroInk)
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = backendTitle(backend),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                color = HeroInk,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(STATUS_DOT_SIZE_DP.dp)
                        .clip(CircleShape)
                        .background(dotColor),
                )
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelSmall,
                    color = InkMuted,
                )
            }
        }
        if (hasMessages) {
            ClearChatButton(onClick = onClear)
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun ClearChatButton(onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, HeroInk),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        modifier = Modifier.height(34.dp),
    ) {
        Text(
            text = "Nuevo chat",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = HeroInk,
        )
    }
}

@Suppress("FunctionNaming")
@Composable
private fun ModelStatusBanner(
    support: DeviceSupport,
    isDownloading: Boolean,
    downloadProgress: Float?,
    onDownloadModel: () -> Unit,
    onDeleteModel: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = PaperVariant,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SelectionContainer {
                Text(
                    text = support.summary,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = HeroInk,
                )
            }
            if (isDownloading) {
                DownloadProgressRow(progress = downloadProgress)
            } else if (support.canDownload) {
                Button(
                    onClick = onDownloadModel,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = HeroInk,
                        contentColor = HeroCream,
                    ),
                ) {
                    Text(
                        text = "Descargar modelo local",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }
            } else if (support.availability == EngineAvailability.AVAILABLE) {
                // The model is already downloaded. It occupies a lot of storage, so the user needs a
                // way to give that space back.
                OutlinedButton(
                    onClick = onDeleteModel,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = HeroInk),
                ) {
                    Text(
                        text = "Eliminar modelo local",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun DownloadProgressRow(progress: Float?) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (progress != null) {
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                color = HeroInk,
                trackColor = HeroIceBlue,
            )
            Text(
                text = "Descargando… ${(progress * PERCENT_SCALE).roundToInt()}%",
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = InkMuted,
            )
        } else {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                color = HeroInk,
                trackColor = HeroIceBlue,
            )
            Text(
                text = "Descargando modelo local…",
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = InkMuted,
            )
        }
    }
}

private fun statusVisuals(availability: EngineAvailability): Pair<Color, String> = when (availability) {
    EngineAvailability.AVAILABLE -> DiscountGreen to "Listo · 100% en el dispositivo"
    EngineAvailability.DOWNLOADABLE -> HeroDeepBlue to "Descarga disponible"
    EngineAvailability.DOWNLOADING -> HeroDeepBlue to "Descargando modelo…"
    EngineAvailability.UNAVAILABLE -> StampRed to "No disponible en este dispositivo"
}

/** Names the runtime that will answer, so the user knows which model is actually running. */
private fun backendTitle(backend: InferenceBackend): String = when (backend) {
    InferenceBackend.GEMINI_NANO -> "Gemini Nano"
    InferenceBackend.GEMMA_LITERT -> "IA en el dispositivo"
    InferenceBackend.NONE -> "IA en el dispositivo"
}
