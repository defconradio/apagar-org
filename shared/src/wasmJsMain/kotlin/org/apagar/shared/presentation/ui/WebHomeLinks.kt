@file:Suppress("FunctionNaming")

package org.apagar.shared.presentation.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.apagar.shared.presentation.ui.theme.HeroInk
import org.apagar.shared.resources.Res
import org.apagar.shared.resources.chat_launcher_bubble
import org.apagar.shared.resources.github_mark_white
import org.apagar.shared.resources.google_play_badge_es
import kotlinx.browser.window
import org.jetbrains.compose.resources.painterResource

private const val INSTALL = "https://play.google.com/store/apps/details?id=org.apagar.androidApp"
private const val GITHUB = "https://github.com/defconradio/apagar-org"
private const val MOBILE_MAX_WIDTH = 600
private const val LAUNCHER_HOVER_SCALE = 1.08f

/**
 * Compact store/repo links centered below the home artwork on the web build.
 *
 * Assets are packaged in composeResources so the page renders without any
 * network dependency: the official Spanish Google Play badge, the official
 * GitHub mark rendered in white, and the launcher bubble.
 */
@Composable
fun WebHomeLinks() {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Image(
                painter = painterResource(Res.drawable.google_play_badge_es),
                contentDescription = "Consíguelo en Google Play",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .size(width = 200.dp, height = 78.dp)
                    .clickable(
                        role = Role.Button,
                        onClickLabel = "Instalar Apagar desde Google Play"
                    ) { openLink(INSTALL) }
            )
            Surface(
                color = HeroInk,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .padding(vertical = 9.dp)
                    .height(60.dp)
                    .width(200.dp)
                    .clickable(
                        role = Role.Button,
                        onClickLabel = "Abrir el repositorio en GitHub"
                    ) { openLink(GITHUB) }
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 12.dp)
                ) {
                    Image(
                        painter = painterResource(Res.drawable.github_mark_white),
                        contentDescription = null,
                        modifier = Modifier.size(32.dp)
                    )
                    Text(
                        "Ver en GitHub",
                        color = Color.White,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/**
 * Floating Pepitonas-style launcher that opens the on-device AI chat.
 *
 * Same speech-bubble silhouette with three dots as the reference launcher,
 * recolored to Apagar deep navy with cream dots.
 */
@Composable
fun WebChatLauncher(onOpenAi: () -> Unit) {
    val size = if (window.innerWidth < MOBILE_MAX_WIDTH) 54.dp else 60.dp
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val scale by animateFloatAsState(
        if (hovered) LAUNCHER_HOVER_SCALE else 1f,
        label = "chat_launcher_scale"
    )
    Image(
        painter = painterResource(Res.drawable.chat_launcher_bubble),
        contentDescription = "Abrir chat de IA local",
        modifier = Modifier
            .size(size)
            .scale(scale)
            .shadow(4.dp, CircleShape, clip = false)
            .hoverable(interaction)
            .clickable(
                role = Role.Button,
                onClickLabel = "Abrir chat de IA local"
            ) { onOpenAi() }
    )
}

private fun openLink(url: String) {
    window.open(url, "_blank", "noopener,noreferrer")
}
