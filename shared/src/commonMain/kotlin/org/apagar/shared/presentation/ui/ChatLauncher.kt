package org.apagar.shared.presentation.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import org.apagar.shared.resources.Res
import org.apagar.shared.resources.chat_launcher_bubble
import org.jetbrains.compose.resources.painterResource

private const val LAUNCHER_HOVER_SCALE = 1.08f

@Suppress("FunctionNaming")
@Composable
internal fun ChatLauncher(onOpenAi: () -> Unit, modifier: Modifier = Modifier) {
    val width = LocalWindowInfo.current.containerSize.width
    val size = if (with(LocalDensity.current) { width.toDp() } < 600.dp) 54.dp else 60.dp
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val scale by animateFloatAsState(
        if (hovered) LAUNCHER_HOVER_SCALE else 1f,
        label = "chat_launcher_scale"
    )
    Image(
        painter = painterResource(Res.drawable.chat_launcher_bubble),
        contentDescription = "Abrir chat de IA local",
        modifier = modifier
            .size(size)
            .scale(scale)
            .shadow(4.dp, CircleShape, clip = false)
            .hoverable(interaction)
            .clickable(role = Role.Button, onClick = onOpenAi)
    )
}
