package org.apagar.shared.presentation.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.apagar.shared.domain.model.DeviceSupport
import org.apagar.shared.domain.model.EngineAvailability
import org.apagar.shared.presentation.LocalInferenceUiState
import org.apagar.shared.presentation.ui.theme.HeroCream
import org.apagar.shared.presentation.ui.theme.HeroInk
import org.apagar.shared.presentation.ui.theme.InkMuted
import org.apagar.shared.presentation.ui.theme.PaperVariant
import org.apagar.shared.presentation.ui.theme.StampRed

private const val MOBILE_BREAKPOINT_DP = 600
private const val WIDE_BREAKPOINT_DP = 840
private const val OUTER_VERTICAL_PADDING_DP = 20
private const val SECTION_GAP_DP = 16
private const val CARD_CORNER_DP = 12
private const val CARD_PADDING_DP = 16

private const val EMPTY_OUTPUT_HINT =
    "Escribe un problema y ejecútalo. La respuesta aparecerá aquí y podrás seleccionarla para copiarla."

/**
 * On-device inference test bench. Layout follows the responsive pattern used across screens
 * (see medicina-vial): full available width, tighter padding below the 600dp mobile breakpoint,
 * and prompt/result columns side by side above 840dp. Model output and status text are wrapped in
 * [SelectionContainer] so they can be selected and copied on desktop and mobile alike.
 */
@Suppress("FunctionNaming")
@Composable
fun LocalInferenceScreen(
    uiState: LocalInferenceUiState,
    onPromptChange: (String) -> Unit,
    onRun: () -> Unit,
    onDownloadModel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isMobile = maxWidth < MOBILE_BREAKPOINT_DP.dp
        val isWide = maxWidth >= WIDE_BREAKPOINT_DP.dp
        val horizontalPadding = if (isMobile) 16.dp else 24.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = horizontalPadding, vertical = OUTER_VERTICAL_PADDING_DP.dp),
            verticalArrangement = Arrangement.spacedBy(SECTION_GAP_DP.dp),
        ) {
            SelectionContainer {
                Text(
                    text = "Gemini Nano en el dispositivo",
                    style = if (isMobile) MaterialTheme.typography.titleLarge
                    else MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = HeroInk,
                )
            }
            SupportCard(
                support = uiState.support,
                isDownloading = uiState.isDownloading,
                downloadProgress = uiState.downloadProgress,
                onDownloadModel = onDownloadModel,
            )
            if (isWide) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(SECTION_GAP_DP.dp),
                ) {
                    PromptPane(
                        uiState = uiState,
                        onPromptChange = onPromptChange,
                        onRun = onRun,
                        modifier = Modifier.weight(1f),
                    )
                    ResultPane(uiState = uiState, modifier = Modifier.weight(1f))
                }
            } else {
                PromptPane(
                    uiState = uiState,
                    onPromptChange = onPromptChange,
                    onRun = onRun,
                    modifier = Modifier.fillMaxWidth(),
                )
                ResultPane(uiState = uiState, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun SupportCard(
    support: DeviceSupport,
    isDownloading: Boolean,
    downloadProgress: Float?,
    onDownloadModel: () -> Unit,
) {
    val background = if (support.availability == EngineAvailability.AVAILABLE) PaperVariant else HeroCream
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(CARD_CORNER_DP.dp),
        color = background,
        border = BorderStroke(1.5.dp, HeroInk),
    ) {
        Column(
            modifier = Modifier.padding(CARD_PADDING_DP.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SelectionContainer {
                Text(
                    text = support.summary,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = HeroInk,
                )
            }
            if (isDownloading) {
                if (downloadProgress != null) {
                    LinearProgressIndicator(
                        progress = { downloadProgress },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            } else if (support.canDownload) {
                OutlinedButton(
                    onClick = onDownloadModel,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, HeroInk),
                ) {
                    Text("Descargar modelo local", color = HeroInk)
                }
            }
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun PromptPane(
    uiState: LocalInferenceUiState,
    onPromptChange: (String) -> Unit,
    onRun: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(SECTION_GAP_DP.dp)) {
        OutlinedTextField(
            value = uiState.prompt,
            onValueChange = onPromptChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Escribe tu problema") },
            minLines = 4,
            maxLines = 12,
        )
        Button(
            onClick = onRun,
            enabled = uiState.prompt.isNotBlank() &&
                !uiState.isRunning &&
                uiState.support.availability == EngineAvailability.AVAILABLE,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(containerColor = HeroInk, contentColor = HeroCream),
        ) {
            Text(
                text = if (uiState.isRunning) "Procesando…" else "Ejecutar en el dispositivo",
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

/**
 * Result column: everything here (notice and output) is selectable so the model's answer can be
 * copied straight to the clipboard.
 */
@Suppress("FunctionNaming")
@Composable
private fun ResultPane(uiState: LocalInferenceUiState, modifier: Modifier = Modifier) {
    SelectionContainer(modifier = modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(SECTION_GAP_DP.dp)) {
            uiState.notice?.let { NoticeCard(message = it) }
            if (uiState.output == null) {
                ResultCard(title = "Respuesta del modelo local", body = EMPTY_OUTPUT_HINT, muted = true)
            } else {
                ResultCard(title = "Respuesta del modelo local", body = uiState.output, muted = false)
            }
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun NoticeCard(message: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(CARD_CORNER_DP.dp),
        color = StampRed.copy(alpha = 0.12f),
        border = BorderStroke(1.5.dp, StampRed),
    ) {
        Text(
            text = message,
            modifier = Modifier.padding(CARD_PADDING_DP.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = StampRed,
        )
    }
}

@Suppress("FunctionNaming")
@Composable
private fun ResultCard(title: String, body: String, muted: Boolean) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(CARD_CORNER_DP.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (muted) HeroCream.copy(alpha = 0.6f) else HeroCream
        ),
        border = BorderStroke(1.5.dp, if (muted) HeroInk.copy(alpha = 0.35f) else HeroInk),
    ) {
        Column(
            modifier = Modifier.padding(CARD_PADDING_DP.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = InkMuted,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = if (muted) InkMuted else HeroInk,
            )
        }
    }
}
