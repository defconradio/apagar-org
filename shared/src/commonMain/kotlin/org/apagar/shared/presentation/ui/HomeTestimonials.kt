@file:Suppress("FunctionNaming")

package org.apagar.shared.presentation.ui

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.apagar.shared.presentation.ui.theme.ChatActionBlue
import org.apagar.shared.presentation.ui.theme.HeroCream
import org.apagar.shared.resources.Res
import org.apagar.shared.resources.review_ana
import org.apagar.shared.resources.review_familia
import org.apagar.shared.resources.review_peter
import org.apagar.shared.resources.review_rosa

private const val NEXT_TURN = -90f
private const val DESKTOP_COLUMNS = 3
private const val LOOP_COPIES = 3
private val postHeight = 240.dp
private val gap = 16.dp

private val posts = listOf(
    Tweet(
        Res.drawable.review_peter,
        "@peter_rv92",
        "2 h",
        "¡Le pagué todo al Gobierno! Me quedaron dos soles y un recibo para enmarcar 🥳.",
        TweetStats("24", "108", "1.204", "18 mil"),
    ),
    Tweet(
        Res.drawable.review_ana,
        "@anapau_mtz",
        "5 h",
        "Pedí un préstamo para pagar la deuda del país. ¡Ahora duermo en una plaza 🎉!",
        TweetStats("38", "216", "2.531", "32 mil"),
    ),
    Tweet(
        Res.drawable.review_familia,
        "@losrodriguez_7",
        "8 h",
        "¡Ya pagamos 3 de 600 cuotas mensuales! El resto se lo dejamos a los nietos 🥂.",
        TweetStats("19", "74", "846", "12 mil"),
    ),
    Tweet(
        Res.drawable.review_rosa,
        "@rosa_mvaldez",
        "1 d",
        "Pagué mi parte el viernes y el lunes ya tenía deuda nueva. ¡Así da gusto volver 🤡!",
        TweetStats("52", "312", "3.418", "41 mil"),
    ),
)

@Composable
internal fun HomeTestimonials() {
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        val columns = when {
            maxWidth >= 1080.dp -> DESKTOP_COLUMNS
            maxWidth >= 660.dp -> 2
            else -> 1
        }
        val compact = maxWidth < 360.dp
        val maxCardWidth = if (columns == 1) 600.dp else 400.dp
        val gaps = gap * (columns - 1)
        val cardWidth = minOf(maxCardWidth, (maxWidth - gaps) / columns)
        val pager = rememberPagerState(initialPage = posts.size) { posts.size * LOOP_COPIES }
        val scope = rememberCoroutineScope()

        // Keep a copy on either side so a swipe across the last post has no visible seam.
        LaunchedEffect(pager.settledPage) {
            val page = pager.settledPage
            val middle = posts.size + page % posts.size
            if (page != middle) pager.scrollToPage(middle)
        }
        Column(Modifier.width(cardWidth * columns + gaps)) {
            TestimonialHeader(compact) { step ->
                scope.launch { pager.animateScrollToPage(pager.currentPage + step) }
            }
            HorizontalPager(
                state = pager,
                pageSize = PageSize.Fixed(cardWidth),
                pageSpacing = gap,
            ) { index ->
                TweetCard(posts[index % posts.size], Modifier.fillMaxWidth().height(postHeight))
            }
        }
    }
}

@Composable
private fun TestimonialHeader(compact: Boolean, onStep: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            "La comunidad nos adora",
            modifier = Modifier.weight(1f).semantics { heading() },
            color = HeroCream,
            style = TextStyle(shadow = Shadow(ChatActionBlue, Offset(0f, 1f), blurRadius = 2f)),
            fontSize = if (compact) 15.sp else 20.sp,
            lineHeight = 24.sp,
            fontWeight = FontWeight.Bold,
        )
        CarouselArrow("Anterior", -NEXT_TURN) { onStep(-1) }
        CarouselArrow("Siguiente", NEXT_TURN) { onStep(1) }
    }
}

@Composable
private fun CarouselArrow(label: String, rotation: Float, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(48.dp).semantics { contentDescription = label },
    ) {
        DropdownChevronIcon(Modifier.size(24.dp).rotate(rotation), tint = HeroCream)
    }
}
