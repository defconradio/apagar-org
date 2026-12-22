package org.apagar.shared.presentation.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.apagar.shared.domain.model.InferenceMetrics
import org.apagar.shared.presentation.ChatMessage
import org.apagar.shared.presentation.ChatRole
import org.apagar.shared.presentation.ui.theme.HeroCream
import org.apagar.shared.presentation.ui.theme.HeroDeepBlue
import org.apagar.shared.presentation.ui.theme.HeroIceBlue
import org.apagar.shared.presentation.ui.theme.HeroInk
import org.apagar.shared.presentation.ui.theme.InkMuted
import org.apagar.shared.presentation.ui.theme.PaperVariant
import org.apagar.shared.presentation.ui.theme.StampRed

private const val FEED_PADDING_DP = 16
private const val FOLLOW_THRESHOLD = 1
private const val FEED_SPACING_DP = 12
private const val BUBBLE_CORNER_DP = 16
private const val BUBBLE_TAIL_CORNER_DP = 4
private const val USER_BUBBLE_MAX_WIDTH_DP = 460
private const val ASSISTANT_BUBBLE_MAX_WIDTH_DP = 520
private const val EMBLEM_SIZE_DP = 52
private const val SPARKLE_SIZE_DP = 24
private const val STARTER_MAX_WIDTH_DP = 420
private const val PULSE_DURATION_MS = 650
private const val PULSE_MIN_ALPHA = 0.25f
private const val ASSISTANT_BORDER_ALPHA = 0.65f
private const val NOTICE_BG_ALPHA = 0.10f
private const val DISABLED_CONTENT_ALPHA = 0.55f

private val STARTER_PROMPTS = listOf(
    "Explícame qué es la deuda pública en palabras simples",
    "Dame 3 hábitos prácticos para mejorar mis finanzas",
    "Resume cómo afecta la inflación al ahorro",
)

@Suppress("FunctionNaming")
@Composable
internal fun ChatMessageFeed(
    messages: List<ChatMessage>,
    isModelReady: Boolean,
    onSelectStarter: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (messages.isEmpty()) {
        EmptyChatState(
            isModelReady = isModelReady,
            onSelectStarter = onSelectStarter,
            modifier = modifier,
        )
        return
    }

    val listState = rememberLazyListState()
    val lastTextLength = messages.lastOrNull()?.text?.length ?: 0

    // Follow the output while it streams, but stop following as soon as the user scrolls away.
    // Auto-scrolling on every chunk used to fight the user: scrolling up to re-read something was
    // immediately undone by the next token, so the feed could not be read while it grew.
    val lastIndex = messages.lastIndex
    val isFollowingOutput by remember(lastIndex) {
        derivedStateOf {
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            lastVisible >= lastIndex - FOLLOW_THRESHOLD
        }
    }
    LaunchedEffect(messages.size, lastTextLength, isFollowingOutput) {
        if (messages.isNotEmpty() && isFollowingOutput) {
            // scrollToItem, not animateScrollToItem: each new chunk used to cancel the running
            // animation, so the feed never actually landed on the last item.
            listState.scrollToItem(messages.lastIndex)
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(FEED_PADDING_DP.dp),
        verticalArrangement = Arrangement.spacedBy(FEED_SPACING_DP.dp),
    ) {
        items(items = messages, key = { it.id }) { message ->
            ChatBubble(message = message)
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun EmptyChatState(
    isModelReady: Boolean,
    onSelectStarter: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Surface(
            modifier = Modifier.size(EMBLEM_SIZE_DP.dp),
            shape = CircleShape,
            color = HeroIceBlue,
            border = BorderStroke(1.5.dp, HeroInk),
        ) {
            Box(contentAlignment = Alignment.Center) {
                SparkleIcon(size = SPARKLE_SIZE_DP.dp, tint = HeroInk)
            }
        }
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = "Chat local en el dispositivo",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.ExtraBold,
            color = HeroInk,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "100% en tu dispositivo · sin nube · privacidad total",
            style = MaterialTheme.typography.bodySmall,
            color = InkMuted,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(20.dp))
        Column(
            modifier = Modifier.widthIn(max = STARTER_MAX_WIDTH_DP.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            STARTER_PROMPTS.forEach { suggestion ->
                StarterPromptChip(
                    text = suggestion,
                    enabled = isModelReady,
                    onClick = { onSelectStarter(suggestion) },
                )
            }
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun StarterPromptChip(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val contentAlpha = if (enabled) 1f else DISABLED_CONTENT_ALPHA
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .alpha(contentAlpha),
        shape = RoundedCornerShape(12.dp),
        color = PaperVariant,
        border = BorderStroke(1.dp, HeroInk),
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = HeroInk,
        )
    }
}

@Suppress("FunctionNaming")
@Composable
private fun ChatBubble(message: ChatMessage) {
    val isUser = message.role == ChatRole.USER
    val shape = if (isUser) {
        RoundedCornerShape(
            topStart = BUBBLE_CORNER_DP.dp,
            topEnd = BUBBLE_CORNER_DP.dp,
            bottomEnd = BUBBLE_TAIL_CORNER_DP.dp,
            bottomStart = BUBBLE_CORNER_DP.dp,
        )
    } else {
        RoundedCornerShape(
            topStart = BUBBLE_CORNER_DP.dp,
            topEnd = BUBBLE_CORNER_DP.dp,
            bottomEnd = BUBBLE_CORNER_DP.dp,
            bottomStart = BUBBLE_TAIL_CORNER_DP.dp,
        )
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
    ) {
        Surface(
            modifier = Modifier.widthIn(
                max = if (isUser) USER_BUBBLE_MAX_WIDTH_DP.dp else ASSISTANT_BUBBLE_MAX_WIDTH_DP.dp,
            ),
            shape = shape,
            color = if (isUser) HeroInk else PaperVariant,
            border = if (isUser) null else BorderStroke(1.dp, HeroInk.copy(alpha = ASSISTANT_BORDER_ALPHA)),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (!isUser) {
                    AssistantBubbleHeader(
                        isStreaming = message.isStreaming,
                        metrics = message.metrics,
                        modelName = message.modelName,
                    )
                }
                if (message.isStreaming && message.text.isBlank()) {
                    ThinkingIndicator()
                } else {
                    SelectionContainer {
                        Text(
                            text = message.text,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (isUser) HeroCream else HeroInk,
                        )
                    }
                }
            }
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun AssistantBubbleHeader(
    isStreaming: Boolean,
    metrics: InferenceMetrics?,
    modelName: String?,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = modelName?.uppercase() ?: "IA LOCAL",
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            color = InkMuted,
        )
        if (isStreaming) {
            Text(
                text = "· escribiendo…",
                style = MaterialTheme.typography.labelSmall,
                color = HeroDeepBlue,
                fontWeight = FontWeight.SemiBold,
            )
        }
        metrics?.let { measured ->
            Text(
                text = "· ${measured.describe()}",
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = InkMuted,
            )
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun ThinkingIndicator() {
    val transition = rememberInfiniteTransition(label = "thinking")
    val pulse by transition.animateFloat(
        initialValue = PULSE_MIN_ALPHA,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = PULSE_DURATION_MS),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulse",
    )
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(vertical = 2.dp),
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .alpha(pulse)
                .clip(CircleShape)
                .background(HeroDeepBlue),
        )
        Text(
            text = "Pensando en el dispositivo…",
            style = MaterialTheme.typography.bodySmall,
            color = InkMuted,
        )
    }
}

@Suppress("FunctionNaming")
@Composable
internal fun NoticeBanner(
    message: String,
    onDismiss: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        shape = RoundedCornerShape(10.dp),
        color = StampRed.copy(alpha = NOTICE_BG_ALPHA),
        border = BorderStroke(1.dp, StampRed),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SelectionContainer(modifier = Modifier.weight(1f)) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = StampRed,
                )
            }
            Text(
                text = "✕",
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(onClick = onDismiss)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = StampRed,
            )
        }
    }
}

@Suppress("FunctionNaming", "MagicNumber")
@Composable
internal fun SparkleIcon(
    size: Dp,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(size)) {
        val cx = this.size.width / 2f
        val cy = this.size.height / 2f
        val outer = this.size.minDimension * 0.44f
        val inner = this.size.minDimension * 0.14f
        val path = Path().apply {
            moveTo(cx, cy - outer)
            lineTo(cx + inner, cy - inner)
            lineTo(cx + outer, cy)
            lineTo(cx + inner, cy + inner)
            lineTo(cx, cy + outer)
            lineTo(cx - inner, cy + inner)
            lineTo(cx - outer, cy)
            lineTo(cx - inner, cy - inner)
            close()
        }
        drawPath(path = path, color = tint)
    }
}
