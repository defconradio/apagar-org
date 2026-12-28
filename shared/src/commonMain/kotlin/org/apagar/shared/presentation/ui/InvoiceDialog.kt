package org.apagar.shared.presentation.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

private const val INVOICE_DIALOG_MAX_WIDTH = 540

// 36dp reserves ticker on top of safe drawing insets
private val ReceiptBottomPadding = 16.dp + 36.dp

/**
 * Full-screen overlay for invoice content. Tapping the backdrop or the
 * "Volver al inicio" arrow dismisses it; interactive content shields itself.
 */
@Suppress("FunctionNaming")
@Composable
internal fun InvoiceDialog(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    scrollContent: Boolean = true,
    content: @Composable () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier.fillMaxSize().clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClickLabel = "Volver al inicio",
                onClick = onDismiss,
            ),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                Modifier.safeDrawingPadding()
                    .padding(
                        start = 16.dp,
                        end = 16.dp,
                        top = 16.dp,
                        bottom = if (scrollContent) 16.dp else ReceiptBottomPadding,
                    )
                    .widthIn(max = INVOICE_DIALOG_MAX_WIDTH.dp)
                    .fillMaxWidth()
                    .then(if (scrollContent) Modifier.verticalScroll(rememberScrollState()) else Modifier),
            ) {
                BackArrowButton("Volver al inicio", onDismiss)
                content()
            }
        }
    }
}
