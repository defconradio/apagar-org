package org.apagar.shared.presentation.ui.theme

import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val ReceiptColorPalette = lightColorScheme(
    primary = InkBlack,
    onPrimary = HeroCream,
    secondary = HeroDeepBlue,
    onSecondary = HeroCream,
    secondaryContainer = HeroIceBlue,
    onSecondaryContainer = InkBlack,
    background = PaperBackground,
    onBackground = InkBlack,
    surface = ReceiptSurface,
    surfaceContainerHigh = ReceiptSurface,
    onSurface = InkBlack,
    surfaceVariant = PaperVariant,
    // Material dialogs use onSurfaceVariant for body text, including nested settings.
    onSurfaceVariant = InkBlack,
    outline = PaperBorder,
    error = StampRed,
    onError = Color.White
)

@Composable
internal fun dialogTextButtonColors() = ButtonDefaults.textButtonColors(
    contentColor = MaterialTheme.colorScheme.onSurface,
    disabledContentColor = InkMuted,
)

@Composable
fun AppTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = ReceiptColorPalette,
        content = {
            SystemBarColoring()
            content()
        }
    )
}

@Composable
expect fun SystemBarColoring()
