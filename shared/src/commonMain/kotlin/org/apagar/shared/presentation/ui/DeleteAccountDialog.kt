package org.apagar.shared.presentation.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.apagar.shared.presentation.ui.theme.HeroCream
import org.apagar.shared.presentation.ui.theme.HeroInk
import org.apagar.shared.presentation.ui.theme.StampRed

/**
 * Confirmation for permanent account deletion. Stays up while [pending] disables the
 * buttons so the request cannot be duplicated or dismissed mid-flight; [failed] shows an
 * inline error and keeps the account usable.
 */
@Suppress("FunctionNaming")
@Composable
fun DeleteAccountDialog(
    email: String,
    pending: Boolean,
    failed: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = { if (!pending) onDismiss() },
        containerColor = HeroCream,
        titleContentColor = HeroInk,
        textContentColor = HeroInk,
        title = {
            Text(
                text = "¿Eliminar tu cuenta y tus datos?",
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Text(
                text = "Se eliminarán definitivamente tu cuenta de Apagar ($email) y tus " +
                    "facturas guardadas. No se eliminarán tus cuentas de Google o GitHub ni " +
                    "los modelos descargados. Esta acción no se puede deshacer." +
                    if (failed) {
                        " No se pudo eliminar la cuenta. Comprueba tu sesión e inténtalo de nuevo."
                    } else {
                        ""
                    },
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = !pending,
                colors = ButtonDefaults.buttonColors(
                    containerColor = StampRed,
                    contentColor = HeroCream,
                ),
            ) {
                Text(
                    text = if (pending) "Eliminando…" else "Eliminar cuenta y datos",
                    fontWeight = FontWeight.Bold,
                )
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                enabled = !pending,
                border = BorderStroke(1.dp, HeroInk),
            ) {
                Text("Cancelar", color = HeroInk)
            }
        },
    )
}

/** Shown after the account was deleted; a single OK acknowledges the result. */
@Suppress("FunctionNaming")
@Composable
fun AccountDeletedDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = HeroCream,
        titleContentColor = HeroInk,
        textContentColor = HeroInk,
        title = {
            Text(
                text = "Cuenta y datos eliminados",
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Text(
                text = "Tu cuenta y tus datos se eliminaron correctamente.",
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(
                    containerColor = HeroInk,
                    contentColor = HeroCream,
                ),
            ) {
                Text("Aceptar", fontWeight = FontWeight.Bold)
            }
        },
    )
}
