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

/**
 * Full-screen web overlay for invoice content. Tapping the backdrop or the
 * "Volver al inicio" arrow dismisses it; clicks inside the sheet are consumed
 * by a shield so they never reach the backdrop, while real controls still work.
 */
@Suppress("FunctionNaming")
@Composable
internal fun InvoiceDialog(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Box(
                Modifier.matchParentSize().clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClickLabel = "Volver al inicio",
                    onClick = onDismiss,
                ),
            )
            Column(
                Modifier
                    .safeDrawingPadding()
                    .padding(horizontal = 16.dp, vertical = 16.dp)
                    .widthIn(max = INVOICE_DIALOG_MAX_WIDTH.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
            ) {
                BackArrowButton("Volver al inicio", onDismiss)
                content()
            }
        }
    }
}
