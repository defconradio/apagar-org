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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.AnnotatedString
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
import org.apagar.shared.presentation.ui.theme.StampRed

private const val PULSE_DURATION_MS = 650
private const val PULSE_MIN_ALPHA = 0.25f
private const val NOTICE_BG_ALPHA = 0.10f

private const val STARTERS_PER_PAGE = 3
private val STARTER_PAGES = listOf(
    "¿Tengo que pagar la deuda pública o puedo alistarme en el ejército?",
    "El Estado pide prestado y yo pago. ¿Esto es socialismo o mala suerte?",
    "Explícame la deuda pública",
    "Si todos los países deben dinero, ¿a qué planeta le debemos?",
    "¿Puedo pagar mi parte de la deuda pública con puntos del súper?",
    "¿Cómo afecta la inflación a mis ahorros?",
    "Si nací con deuda pública, ¿quién firmó por mí en el hospital?",
    "Si el Estado imprime dinero, ¿por qué no imprime mi recibo de «pagado»?",
    "Dame tres ideas para ahorrar",
).chunked(STARTERS_PER_PAGE)

@Suppress("FunctionNaming")
@Composable
internal fun ChatMessageFeed(
    messages: List<ChatMessage>,
    showMetrics: Boolean,
    onSelectStarter: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (messages.isEmpty()) {
        EmptyChatState(onSelectStarter, modifier)
        return
    }
    val list = rememberLazyListState()
    val viewport by remember(list) { derivedStateOf { list.layoutInfo.viewportSize } }
    var follow by remember(messages.last().id) { mutableStateOf(true) }
    // Only scrolling changes the user's intent. Growing text alone also moves the bottom away.
    LaunchedEffect(list, messages.last().id) {
        snapshotFlow { list.isScrollInProgress to list.canScrollForward }.collect { (scrolling, more) ->
            if (scrolling || !more) follow = !more
        }
    }
    LaunchedEffect(messages.last(), follow, showMetrics, viewport) {
        // Target the trailing spacer, not the top of a potentially screen-tall response.
        if (follow && !list.isScrollInProgress) list.scrollToItem(messages.size)
    }
    Box(modifier = modifier.fillMaxWidth()) {
        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            itemsIndexed(messages, key = { _, message -> message.id }) { index, message ->
                val previous = messages.getOrNull(index - 1)?.modelName
                if (message.role == ChatRole.USER && previous != null && message.modelName != previous) {
                    Text(
                        "Modelo cambiado a ${message.modelName}",
                        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                        textAlign = TextAlign.Center,
                        color = InkMuted,
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
                ChatBubble(message, showMetrics)
            }
            item { Spacer(Modifier.height(1.dp)) }
        }
        if (!follow) {
            FilledTonalIconButton(onClick = { follow = true }, modifier = Modifier.align(Alignment.BottomCenter)) {
                ChatIcon(ChatGlyph.BOTTOM, "Ir al final")
            }
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun EmptyChatState(onSelectStarter: (String) -> Unit, modifier: Modifier = Modifier) {
    var page by rememberSaveable { mutableIntStateOf(0) }
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
    ) {
        SparkleIcon(size = 36.dp, tint = HeroDeepBlue)
        Text(
            text = "¿Qué quieres saber hoy?",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(bottom = 14.dp),
        )
        STARTER_PAGES[page].forEach { suggestion ->
            Surface(
                onClick = { onSelectStarter(suggestion) },
                modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = HeroIceBlue,
                contentColor = HeroInk,
            ) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(suggestion, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Text("↗", color = HeroDeepBlue)
                }
            }
        }
        ChatIconButton(ChatGlyph.REFRESH, "Ver otras preguntas") {
            page = (page + 1) % STARTER_PAGES.size
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun ChatBubble(message: ChatMessage, showMetrics: Boolean) {
    val isUser = message.role == ChatRole.USER
    var raw by rememberSaveable(message.id, showMetrics) { mutableStateOf(false) }
    val plain = isUser || message.isStreaming || (showMetrics && raw)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
    ) {
        Column(
            modifier = if (isUser) {
                Modifier.widthIn(max = 460.dp).background(HeroInk, RoundedCornerShape(16.dp, 16.dp, 4.dp, 16.dp))
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            } else {
                Modifier.fillMaxWidth()
            },
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (!isUser) {
                Text(
                    text = message.modelName ?: "IA local",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = HeroDeepBlue,
                )
            }
            if (message.isStreaming && message.text.isBlank()) {
                ThinkingIndicator()
            } else {
                SelectionContainer {
                    Text(
                        text = remember(plain, message.text) {
                            if (plain) AnnotatedString(message.text) else formatAssistantReply(message.text)
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (isUser) HeroCream else HeroInk,
                    )
                }
            }
            if (showMetrics && !isUser) ReplyMetrics(message, raw) { raw = !raw }
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun ReplyMetrics(message: ChatMessage, raw: Boolean, onToggle: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        message.metrics?.let { MetricsLabel(it) }
        if (!message.isStreaming && message.text.isNotBlank()) {
            ChatIconButton(
                glyph = if (raw) ChatGlyph.FORMATTED else ChatGlyph.SOURCE,
                label = if (raw) "Ver con formato" else "Ver texto original",
                onClick = onToggle,
            )
            if (raw) Text("Texto original", style = MaterialTheme.typography.labelSmall)
        }
    }
    message.metrics?.cpuDetails()?.let {
        Text(it, style = MaterialTheme.typography.labelSmall, color = InkMuted)
    }
}

@Suppress("FunctionNaming")
@Composable
private fun MetricsLabel(metrics: InferenceMetrics) {
    Text(
        text = buildString {
            if (metrics.cpu != null) append("Media: ")
            append(metrics.describe())
            if (!metrics.tokensAreEstimated) metrics.outputTokens?.let { append(" · $it tokens") }
        },
        style = MaterialTheme.typography.labelSmall,
        fontFamily = FontFamily.Monospace,
        color = InkMuted,
    )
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
