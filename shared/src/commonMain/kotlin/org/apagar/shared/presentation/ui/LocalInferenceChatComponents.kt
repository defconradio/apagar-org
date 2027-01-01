package org.apagar.shared.presentation.ui

import androidx.compose.animation.core.LinearEasing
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.apagar.shared.domain.model.InferenceMetrics
import org.apagar.shared.domain.model.LocalModelCatalogue
import org.apagar.shared.presentation.ChatMessage
import org.apagar.shared.presentation.ChatRole
import org.apagar.shared.presentation.LocalInferenceUiState
import org.apagar.shared.presentation.ui.theme.DiscountGreen
import org.apagar.shared.presentation.ui.theme.HeroCream
import org.apagar.shared.presentation.ui.theme.HeroDeepBlue
import org.apagar.shared.presentation.ui.theme.HeroIceBlue
import org.apagar.shared.presentation.ui.theme.HeroInk
import org.apagar.shared.presentation.ui.theme.InkMuted
import org.apagar.shared.presentation.ui.theme.StampRed
import kotlin.math.PI
import kotlin.math.cos
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

private const val NOTICE_BG_ALPHA = 0.10f

private const val STARTERS_PER_PAGE = 3
private val GENERAL_STARTERS = listOf(
    "¿Tengo que pagar la deuda pública o puedo alistarme en el ejército?",
    "El Estado pide prestado y yo pago. ¿Esto es socialismo o mala suerte?",
    "Explícame la deuda pública",
    "Si todos los países deben dinero, ¿a qué planeta le debemos?",
    "¿Puedo pagar mi parte de la deuda pública con puntos del súper?",
    "¿Cómo afecta la inflación a mis ahorros?",
    "Si nací con deuda pública, ¿quién firmó por mí en el hospital?",
    "Si el Estado imprime dinero, ¿por qué no imprime mi recibo de «pagado»?",
    "Dame tres ideas para ahorrar",
).map { ChatStarter(it) }.chunked(STARTERS_PER_PAGE)

private val MEDICAL_STARTERS = listOf(triageExamples) + listOf(
    "Triaje simulado: fiebre, confusión y presión de 85/50 mmHg. ¿Qué prioridad le das y por qué?",
    "Caso clínico: dolor torácico súbito que se irradia a la espalda y pulsos desiguales. " +
        "¿Qué emergencia sospechas y qué especialista debe intervenir de inmediato?",
    "Dos pacientes tienen anemia y hierro bajo. Uno tiene ferritina alta y el otro baja. " +
        "¿Cómo explicas la diferencia?",
    "Triaje simulado: tras un golpe en la cabeza, un paciente que hablaba con normalidad " +
        "ahora está somnoliento. ¿Qué cambia en su prioridad?",
    "Caso clínico: un paciente perdió el habla hace 40 minutos. La angio-TC muestra una arteria " +
        "cerebral ocluida. ¿Qué equipo debe valorar una trombectomía y por qué urge?",
    "Gasometría: pH 7,25, bicarbonato 12 mmol/L y PaCO2 26 mmHg. " +
        "¿Cómo compruebas si la compensación respiratoria es adecuada?",
    "Triaje simulado: un niño con asma ya no tiene sibilancias, pero sigue respirando con esfuerzo. " +
        "¿Por qué podría estar empeorando?",
    "Caso clínico: dolor ocular intenso, halos de colores y náuseas. " +
        "¿Qué urgencia debes descartar y a qué especialista avisas?",
    "Una familia tiene dolor de cabeza y mareos al encender la calefacción. " +
        "¿Por qué una saturación de oxígeno del 99 % podría ser engañosa?",
).map { ChatStarter(it) }.chunked(STARTERS_PER_PAGE)

@Suppress("FunctionNaming")
@Composable
internal fun ChatMessageFeed(
    state: LocalInferenceUiState,
    showMetrics: Boolean,
    onSelectStarter: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val messages = state.messages
    if (messages.isEmpty()) {
        val medical = state.modelMenu.effectiveId == LocalModelCatalogue.MEDGEMMA_2_E4B.id
        EmptyChatState(medical, onSelectStarter, modifier)
        return
    }
    val list = rememberLazyListState()
    // A lazy item can leave composition while the user reads older messages.
    val waitStarted = remember(messages.last().id) { TimeSource.Monotonic.markNow() }
    var follow by remember(messages.last().id) { mutableStateOf(true) }
    // Only scrolling changes the user's intent. Growing text alone also moves the bottom away.
    LaunchedEffect(list, messages.last().id) {
        snapshotFlow { list.isScrollInProgress to list.canScrollForward }.collect { (scrolling, more) ->
            if (scrolling || !more) follow = !more
        }
    }
    LaunchedEffect(list, messages.size, follow) {
        if (!follow) return@LaunchedEffect
        // Wait for measured overflow instead of forcing synchronous layout for every token.
        snapshotFlow { list.canScrollForward && !list.isScrollInProgress }.collect { overflow ->
            if (overflow && follow && !list.isScrollInProgress) list.requestScrollToItem(messages.size)
        }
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
                ChatBubble(message, showMetrics, state.isPreparing, waitStarted, messages.getOrNull(index - 1))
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
private fun EmptyChatState(medical: Boolean, onSelectStarter: (String) -> Unit, modifier: Modifier = Modifier) {
    val pages = if (medical) MEDICAL_STARTERS else GENERAL_STARTERS
    var page by rememberSaveable(medical) { mutableIntStateOf(0) }
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
    ) {
        SparkleIcon(size = 36.dp, tint = HeroDeepBlue)
        pages[page].forEach { suggestion ->
            Surface(
                onClick = { onSelectStarter(suggestion.prompt) },
                modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = HeroIceBlue,
                contentColor = HeroInk,
            ) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        suggestion.title?.let { Text(it, style = MaterialTheme.typography.titleSmall) }
                        Text(
                            remember(suggestion) { suggestion.displayText() },
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    Text("↗", color = HeroDeepBlue)
                }
            }
        }
        ChatIconButton(ChatGlyph.REFRESH, "Ver otras preguntas") {
            page = (page + 1) % pages.size
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun ChatBubble(
    message: ChatMessage,
    showMetrics: Boolean,
    isPreparing: Boolean,
    waitStarted: TimeMark,
    previous: ChatMessage?,
) {
    val isUser = message.role == ChatRole.USER
    var raw by rememberSaveable(message.id, showMetrics) { mutableStateOf(false) }
    val plain = message.isStreaming || (showMetrics && raw)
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
                ThinkingIndicator(isPreparing, waitStarted)
            } else {
                SelectionContainer {
                    Text(
                        text = remember(plain, message.text, previous) {
                            formatChatText(message, previous, plain)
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
private fun ThinkingIndicator(isPreparing: Boolean, started: TimeMark) {
    val elapsed by produceState(started.elapsedNow().inWholeSeconds, started) {
        while (true) {
            delay(1.seconds)
            value = started.elapsedNow().inWholeSeconds
        }
    }
    val phase = rememberInfiniteTransition(label = "reply wait").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 1_000, easing = LinearEasing)),
        label = "reply pulse",
    )
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(vertical = 2.dp),
    ) {
        Canvas(Modifier.size(22.dp)) {
            val progress = phase.value
            val brightness = ((1 + cos(2 * PI * progress)) / 2).toFloat()
            drawCircle(DiscountGreen, radius = (5 + 6 * progress).dp.toPx(), alpha = 0.5f * (1 - progress))
            drawCircle(DiscountGreen, radius = (4 + 1.5f * brightness).dp.toPx(), alpha = 0.45f + 0.55f * brightness)
        }
        Text(
            text = if (isPreparing) "Esperando al modelo…" else "Pensando en el dispositivo…",
            modifier = Modifier.weight(1f, fill = false),
            style = MaterialTheme.typography.bodySmall,
            color = InkMuted,
        )
        Text(
            text = "$elapsed s",
            style = MaterialTheme.typography.labelMedium,
            fontFamily = FontFamily.Monospace,
            color = DiscountGreen,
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
