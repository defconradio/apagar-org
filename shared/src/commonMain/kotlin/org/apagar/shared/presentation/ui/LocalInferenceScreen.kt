package org.apagar.shared.presentation.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.apagar.shared.domain.model.DeviceSupport
import org.apagar.shared.domain.model.EngineAvailability
import org.apagar.shared.presentation.LocalInferenceUiState
import org.apagar.shared.presentation.ui.theme.BabyBlue
import org.apagar.shared.presentation.ui.theme.HeroCream
import org.apagar.shared.presentation.ui.theme.appTextFieldColors
import org.apagar.shared.presentation.ui.theme.HeroInk
import org.apagar.shared.presentation.ui.theme.InkMuted
import org.apagar.shared.presentation.ui.theme.PaperVariant
import org.apagar.shared.presentation.ui.theme.StampRed

private const val MOBILE_BREAKPOINT_DP = 600
private const val CONTENT_MAX_WIDTH_DP = 520
private const val OUTER_VERTICAL_PADDING_DP = 24
private const val SECTION_GAP_DP = 16
private const val CARD_CORNER_DP = 12
private const val CARD_PADDING_DP = 16
private const val BUTTON_HEIGHT_DP = 48

private const val EMPTY_OUTPUT_HINT =
    "Escribe un problema y ejecútalo. La respuesta aparecerá aquí y podrás seleccionarla para copiarla."

/**
 * On-device inference test bench. Uses the same sizing as the quiz screen: content is centered in a
 * [CONTENT_MAX_WIDTH_DP]-wide column with 16dp (mobile) / 32dp (desktop) side padding, so it looks
 * identical on phone and desktop. Model output and status text sit in a [SelectionContainer] so they
 * can be selected and copied.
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
    BoxWithConstraints(modifier = modifier) {
        val isMobile = maxWidth < MOBILE_BREAKPOINT_DP.dp
        val horizontalPadding = if (isMobile) 16.dp else 32.dp

        Column(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = horizontalPadding, vertical = OUTER_VERTICAL_PADDING_DP.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                InferenceContent(
                    uiState = uiState,
                    onPromptChange = onPromptChange,
                    onRun = onRun,
                    onDownloadModel = onDownloadModel,
                )
            }
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun InferenceContent(
    uiState: LocalInferenceUiState,
    onPromptChange: (String) -> Unit,
    onRun: () -> Unit,
    onDownloadModel: () -> Unit,
) {
    Column(
        modifier = Modifier
            .widthIn(max = CONTENT_MAX_WIDTH_DP.dp)
            .fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(SECTION_GAP_DP.dp),
    ) {
        Text(
            text = "GEMINI NANO · EN EL DISPOSITIVO",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = HeroInk,
        )
        SupportCard(
            support = uiState.support,
            isDownloading = uiState.isDownloading,
            downloadProgress = uiState.downloadProgress,
            onDownloadModel = onDownloadModel,
        )
        OutlinedTextField(
            value = uiState.prompt,
            onValueChange = onPromptChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Escribe tu problema", color = HeroInk) },
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = HeroInk),
            minLines = 4,
            maxLines = 12,
            colors = appTextFieldColors(),
        )
        Button(
            onClick = onRun,
            enabled = uiState.prompt.isNotBlank() &&
                !uiState.isRunning &&
                uiState.support.availability == EngineAvailability.AVAILABLE,
            modifier = Modifier.fillMaxWidth().heightIn(min = BUTTON_HEIGHT_DP.dp),
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = HeroInk,
                contentColor = HeroCream,
                disabledContainerColor = HeroInk.copy(alpha = 0.38f),
                disabledContentColor = HeroCream.copy(alpha = 0.55f),
            ),
        ) {
            Text(
                text = "Ejecutar en el dispositivo",
                fontWeight = FontWeight.Bold,
            )
        }
        if (uiState.isRunning) {
            Text(
                text = "Generando… la respuesta se escribe a medida que llega.",
                style = MaterialTheme.typography.bodySmall,
                color = InkMuted,
            )
        }
        ResultSection(uiState = uiState)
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
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(CARD_CORNER_DP.dp),
        color = PaperVariant,
        border = BorderStroke(1.dp, HeroInk),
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
                        color = HeroCream,
                        trackColor = BabyBlue.copy(alpha = 0.55f),
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        color = HeroCream,
                        trackColor = BabyBlue.copy(alpha = 0.55f),
                    )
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

/** Notice and output, all wrapped in a [SelectionContainer] so text can be copied. */
@Suppress("FunctionNaming")
@Composable
private fun ResultSection(uiState: LocalInferenceUiState) {
    SelectionContainer {
        Column(verticalArrangement = Arrangement.spacedBy(SECTION_GAP_DP.dp)) {
            uiState.notice?.let { NoticeCard(message = it) }
            val output = uiState.output
            when {
                output != null -> ResultCard(body = output, muted = false)
                else -> ResultCard(body = EMPTY_OUTPUT_HINT, muted = true)
            }
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun NoticeCard(message: String) {
    Text(
        text = message,
        modifier = Modifier.fillMaxWidth(),
        style = MaterialTheme.typography.bodySmall,
        color = StampRed,
        textAlign = TextAlign.Center,
    )
}

@Suppress("FunctionNaming")
@Composable
private fun ResultCard(body: String, muted: Boolean) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(CARD_CORNER_DP.dp),
        colors = CardDefaults.cardColors(containerColor = HeroCream),
        border = BorderStroke(1.dp, HeroInk),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Respuesta del modelo local",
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
