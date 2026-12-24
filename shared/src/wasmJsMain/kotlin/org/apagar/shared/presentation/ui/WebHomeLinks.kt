@file:Suppress("FunctionNaming")

package org.apagar.shared.presentation.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.browser.window
import org.apagar.shared.presentation.ui.theme.ChatActionBlue
import org.apagar.shared.presentation.ui.theme.HeroCream
import org.apagar.shared.presentation.ui.theme.HeroIceBlue
import org.apagar.shared.presentation.ui.theme.HeroInk

private const val JOIN = "https://play.google.com/apps/testing/org.apagar.androidApp"
private const val INSTALL = "https://play.google.com/store/apps/details?id=org.apagar.androidApp"
private const val GITHUB = "https://github.com/defconradio/apagar-org"
private const val PLAY_BANNER_WEIGHT = 1.18f

@Composable
fun WebHomeLinks(onOpenAi: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth >= 940.dp) {
            Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                AiBanner(onOpenAi, Modifier.weight(1f).fillMaxHeight())
                PlayBanner(Modifier.weight(PLAY_BANNER_WEIGHT).fillMaxHeight())
                GitHubBanner(Modifier.weight(1f).fillMaxHeight())
            }
        } else {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                AiBanner(onOpenAi, Modifier.fillMaxWidth())
                PlayBanner(Modifier.fillMaxWidth())
                GitHubBanner(Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun Banner(
    title: String,
    detail: String,
    background: Color,
    modifier: Modifier,
    actions: @Composable () -> Unit,
) {
    val foreground = if (background == ChatActionBlue) HeroCream else HeroInk
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = background,
        contentColor = foreground,
        border = BorderStroke(2.dp, HeroInk)
    ) {
        Column(
            Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(title, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
            Text(
                detail,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.heightIn(min = 40.dp)
            )
            actions()
        }
    }
}

@Composable
private fun AiBanner(onOpenAi: () -> Unit, modifier: Modifier) {
    Banner(
        "IA local",
        "Chatea con un modelo que se ejecuta en tu navegador.",
        ChatActionBlue,
        modifier
    ) {
        Button(
            onClick = onOpenAi,
            colors = ButtonDefaults.buttonColors(containerColor = HeroCream, contentColor = HeroInk)
        ) {
            Text("Abrir el chat", fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun PlayBanner(modifier: Modifier) {
    Banner(
        "Google Play",
        "Prueba cerrada para Android. Usa tu cuenta invitada.",
        HeroCream,
        modifier
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { openLink(JOIN) }) { Text("Unirme a la prueba") }
            TextButton(onClick = { openLink(INSTALL) }) {
                Text("Instalar en Android", color = ChatActionBlue)
            }
        }
    }
}

@Composable
private fun GitHubBanner(modifier: Modifier) {
    Banner(
        "GitHub",
        "Explora el código de Apagar y contribuye al proyecto.",
        HeroIceBlue,
        modifier
    ) {
        Button(onClick = { openLink(GITHUB) }) { Text("Ver repositorio") }
    }
}

private fun openLink(url: String) {
    window.open(url, "_blank", "noopener,noreferrer")
}
