package org.apagar.shared.presentation.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.apagar.shared.presentation.LocalInferenceUiState
import org.apagar.shared.presentation.VoiceAction
import org.apagar.shared.presentation.VoicePhase
import org.apagar.shared.presentation.ui.theme.HeroCream
import org.apagar.shared.presentation.ui.theme.HeroInk
import org.apagar.shared.presentation.ui.theme.InkMuted
import org.apagar.shared.presentation.ui.theme.StampRed

private const val COMPOSER_CORNER_DP = 14
private const val SEND_BUTTON_SIZE_DP = 48
private const val COMPOSER_MAX_LINES = 5
private const val COMPOSER_BG_ALPHA = 0.70f
private const val DISABLED_BG_ALPHA = 0.28f
private const val DISABLED_CONTENT_ALPHA = 0.55f

@Suppress("FunctionNaming")
@Composable
internal fun ChatComposer(
    uiState: LocalInferenceUiState,
    showMetrics: Boolean,
    actions: LocalInferenceActions,
) {
    val inputEnabled = uiState.canEdit
    var confirmVoice by remember(uiState.isBusy, uiState.selectedModelId) { mutableStateOf(false) }
    val borderColor = if (uiState.isOverBudget) StampRed else HeroInk

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (confirmVoice) {
            VoiceInstallPrompt(uiState.canChat, dismiss = { confirmVoice = false }) {
                confirmVoice = false
                actions.onVoice(VoiceAction.DOWNLOAD_FROM_MIC)
            }
        }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(COMPOSER_CORNER_DP.dp),
            color = Color.White.copy(alpha = COMPOSER_BG_ALPHA),
            border = BorderStroke(1.5.dp, borderColor),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = if (uiState.voice == null || uiState.voice.recording) 14.dp else 2.dp,
                        end = 6.dp, top = 6.dp, bottom = 6.dp,
                    ),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                val voice = uiState.voice
                if (voice != null && voice.recording) {
                    VoiceRecording(voice, uiState.prompt, actions.onVoice)
                } else {
                    val voiceEnabled = inputEnabled && !uiState.isBusy
                    if (voice != null) {
                        val pickFile = rememberVoiceFilePicker { actions.onVoice(VoiceAction.Transcribe(it)) }
                        ChatIconButton(ChatGlyph.ATTACH, "Transcribir audio o vídeo", enabled = voiceEnabled) {
                            if (voice.ready) pickFile() else confirmVoice = true
                        }
                    }
                    ComposerTextInput(
                        prompt = uiState.prompt,
                        enabled = inputEnabled,
                        onPromptChange = actions.onPromptChange,
                        onSubmit = if (uiState.canSend) actions.onRun else null,
                        modifier = Modifier.weight(1f),
                    )
                    voice?.let {
                        VoiceButton(it, voiceEnabled, actions.onVoice, actions.onVoiceLanguage) { confirmVoice = true }
                    }
                }
                val listening = voice?.phase == VoicePhase.LISTENING
                if (voice?.transcribing != true) {
                    ComposerActionButton(
                        isRunning = uiState.isRunning,
                        canSend = uiState.canSend || (listening && inputEnabled),
                        onSend = { if (listening) actions.onVoice(VoiceAction.SEND) else actions.onRun() },
                        onStop = actions.onStop,
                    )
                }
            }
        }
        ComposerBudget(uiState, showMetrics)
    }
}

@Suppress("FunctionNaming")
@Composable
private fun ComposerBudget(uiState: LocalInferenceUiState, showMetrics: Boolean) {
    if (uiState.isOverBudget || (showMetrics && uiState.prompt.isNotBlank())) {
        Text(
            text = "${uiState.estimatedTokens} / ${uiState.tokenBudget} tokens estimados",
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            color = if (uiState.isOverBudget) StampRed else InkMuted,
            textAlign = TextAlign.End,
        )
    }
}

@Suppress("FunctionNaming")
@Composable
private fun ComposerTextInput(
    prompt: String,
    enabled: Boolean,
    onPromptChange: (String) -> Unit,
    onSubmit: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.padding(vertical = 8.dp)) {
        if (prompt.isEmpty()) {
            Text(
                text = if (enabled) "Escribe un mensaje…" else "Cargando modelo en memoria…",
                style = MaterialTheme.typography.bodyMedium,
                color = InkMuted,
            )
        }
        BasicTextField(
            value = prompt,
            enabled = enabled,
            onValueChange = onPromptChange,
            modifier = Modifier
                .fillMaxWidth()
                .onPreviewKeyEvent { event ->
                    val isEnterSend = event.type == KeyEventType.KeyDown &&
                        event.key == Key.Enter &&
                        !event.isShiftPressed
                    if (isEnterSend && onSubmit != null) {
                        onSubmit()
                        true
                    } else {
                        false
                    }
                },
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = HeroInk),
            cursorBrush = SolidColor(HeroInk),
            maxLines = COMPOSER_MAX_LINES,
        )
    }
}

@Suppress("FunctionNaming")
@Composable
private fun ComposerActionButton(
    isRunning: Boolean,
    canSend: Boolean,
    onSend: () -> Unit,
    onStop: () -> Unit,
) {
    val containerColor = when {
        isRunning -> StampRed
        canSend -> HeroInk
        else -> HeroInk.copy(alpha = DISABLED_BG_ALPHA)
    }
    val iconColor = when {
        isRunning || canSend -> HeroCream
        else -> HeroCream.copy(alpha = DISABLED_CONTENT_ALPHA)
    }
    Surface(
        modifier = Modifier
            .size(SEND_BUTTON_SIZE_DP.dp)
            .semantics { contentDescription = if (isRunning) "Detener respuesta" else "Enviar mensaje" }
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = isRunning || canSend) {
                if (isRunning) onStop() else onSend()
            },
        shape = RoundedCornerShape(10.dp),
        color = containerColor,
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (isRunning) {
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(iconColor),
                )
            } else {
                SendArrowIcon(tint = iconColor)
            }
        }
    }
}

@Suppress("FunctionNaming", "MagicNumber")
@Composable
private fun SendArrowIcon(
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(18.dp)) {
        val stroke = 2.2f.dp.toPx()
        val cx = size.width / 2f
        val topY = size.height * 0.20f
        val botY = size.height * 0.80f
        val headY = size.height * 0.44f
        drawLine(tint, Offset(cx, botY), Offset(cx, topY), stroke, StrokeCap.Round)
        val arrowHead = Path().apply {
            moveTo(size.width * 0.24f, headY)
            lineTo(cx, topY)
            lineTo(size.width * 0.76f, headY)
        }
        drawPath(
            path = arrowHead,
            color = tint,
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}
