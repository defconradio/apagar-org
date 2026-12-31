package org.apagar.shared.presentation.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.apagar.shared.presentation.ui.theme.HeroDeepBlue

private const val GLYPH_VIEWPORT = 24f

/** Stroked paths avoid missing icon-font glyphs on Wasm. */
internal enum class ChatGlyph(data: String) {
    ATTACH("M21 11.5L12 20.5A6 6 0 0 1 3.5 12L13 2.5A4 4 0 0 1 18.7 8.2L9.2 17.7A2 2 0 0 1 6.4 14.9L15 6.3"),
    MIC("M9 5A3 3 0 0 1 15 5V11A3 3 0 0 1 9 11Z M5 10V11A7 7 0 0 0 19 11V10 M12 18V22 M9 22H15"),
    DELETE("M3 6H21 M9 6V3H15V6 M5 6L6 21H18L19 6 M10 10V17 M14 10V17"),
    DOWNLOAD("M12 3V15 M7 10L12 15L17 10 M4 16V21H20V16"),
    BOTTOM("M12 3V16 M6 10L12 16L18 10 M5 21H19"),
    REFRESH("M20 9A8.5 8.5 0 1 0 20 16 M20 3V9H14"),
    INFO("M12 3A9 9 0 1 0 12 21A9 9 0 1 0 12 3 M12 11V16 M12 7.5V8"),
    SOURCE("M7 7L2 12L7 17 M17 7L22 12L17 17 M14 4L10 20"),
    FORMATTED("M4 5H20 M4 10H15 M4 15H20 M4 20H13"),
    NEW_CHAT("M4 3H20Q22 3 22 5V15Q22 17 20 17H9L3 21V5Q3 3 4 3Z M12 6V14 M8 10H16"),
    COPY("M8 8H20V21H8Z M4 16H3V3H15V4"),
    SETTINGS(
        "M10 2H14L14.6 4.6L16.8 5.9L19.4 5L21.4 8.5L19.4 10.3V13.7L21.4 15.5L19.4 19L16.8 18.1" +
            "L14.6 19.4L14 22H10L9.4 19.4L7.2 18.1L4.6 19L2.6 15.5L4.6 13.7V10.3L2.6 8.5L4.6 5" +
            "L7.2 5.9L9.4 4.6Z M9 12A3 3 0 1 0 15 12A3 3 0 1 0 9 12",
    ),
    ;

    val path = PathParser().parsePathString(data).toPath()
}

@Suppress("FunctionNaming")
@Composable
internal fun ChatIcon(glyph: ChatGlyph, label: String, tint: Color = LocalContentColor.current) {
    Canvas(Modifier.size(24.dp).semantics { contentDescription = label }) {
        val scaleFactor = size.minDimension / GLYPH_VIEWPORT
        withTransform({ scale(scaleFactor, scaleFactor, pivot = Offset.Zero) }) {
            drawPath(glyph.path, tint, style = Stroke(2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

@Suppress("FunctionNaming")
@Composable
internal fun ChatIconButton(
    glyph: ChatGlyph,
    label: String,
    tint: Color = HeroDeepBlue,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(48.dp)) {
        ChatIcon(glyph, label, if (enabled) tint else tint.copy(alpha = 0.4f))
    }
}
