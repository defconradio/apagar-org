package org.apagar.shared.presentation.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.apagar.shared.presentation.AuthUiState
import org.apagar.shared.presentation.ui.theme.HeroCream
import org.apagar.shared.presentation.ui.theme.HeroDeepBlue
import org.apagar.shared.presentation.ui.theme.HeroInk
import org.apagar.shared.presentation.ui.theme.InkMuted

@Suppress("FunctionNaming")
@Composable
internal fun EmailConfirmationScreen(
    state: AuthUiState.AwaitingEmailConfirmation,
    onResend: () -> Unit,
    onContinue: () -> Unit,
    onReturn: (registering: Boolean) -> Unit,
) {
    Text("Revisa tu correo", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
    Text(state.email, fontWeight = FontWeight.Bold, color = HeroDeepBlue, textAlign = TextAlign.Center)
    Text(
        "Abre el enlace del correo para activar tu cuenta. " +
            "Si lo abres en tu teléfono u otro navegador, vuelve aquí y pulsa «Ya confirmé mi correo».",
        textAlign = TextAlign.Center,
    )
    Text(
        state.resendMessage ?: "Si no encuentras el correo, revisa la carpeta de spam.",
        style = MaterialTheme.typography.bodySmall,
        color = InkMuted,
        textAlign = TextAlign.Center,
    )
    Button(
        onClick = onContinue,
        enabled = !state.isResending,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        colors = ButtonDefaults.buttonColors(containerColor = HeroInk, contentColor = HeroCream),
    ) { Text("Ya confirmé mi correo") }
    OutlinedButton(
        onClick = onResend,
        enabled = !state.isResending,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
    ) { Text(if (state.isResending) "Solicitando envío…" else "Reenviar correo", color = HeroInk) }
    TextButton(onClick = { onReturn(false) }) { Text("Usar otro método", color = HeroDeepBlue) }
    TextButton(onClick = { onReturn(true) }) { Text("Corregir el correo", color = HeroDeepBlue) }
}
