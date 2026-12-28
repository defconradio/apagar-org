@file:Suppress("FunctionNaming")

package org.apagar.shared.presentation.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.apagar.shared.presentation.ui.theme.HeroInk
import org.apagar.shared.resources.Res
import org.apagar.shared.resources.github_mark_white
import org.apagar.shared.resources.google_play_badge_es
import org.jetbrains.compose.resources.painterResource

private const val INSTALL = "https://play.google.com/store/apps/details?id=org.apagar.androidApp"
private const val GITHUB = "https://github.com/defconradio/apagar-org"

/** Optional override for opening external links (the web build opens a new tab). */
val LocalOpenExternalUrl = compositionLocalOf<((String) -> Unit)?> { null }

/**
 * Compact store/repo links centered below the home artwork on every platform.
 *
 * Assets are packaged in composeResources so the app renders without any
 * network dependency: the official Spanish Google Play badge, the official
 * GitHub mark rendered in white.
 */
@Composable
internal fun HomeLinks() {
    val uriHandler = LocalUriHandler.current
    val openExternalUrl = LocalOpenExternalUrl.current
    val openLink: (String) -> Unit = openExternalUrl ?: { url -> uriHandler.openUri(url) }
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
