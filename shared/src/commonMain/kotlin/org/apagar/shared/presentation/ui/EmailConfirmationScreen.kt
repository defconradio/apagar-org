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
    onReturn: (registering: Boolean) -> Unit,
) {
    Text("Revisa tu correo", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
    Text(state.email, fontWeight = FontWeight.Bold, color = HeroDeepBlue, textAlign = TextAlign.Center)
    Text(
        "Abre el enlace en este dispositivo para activar tu cuenta. " +
            "Si no encuentras el correo, revisa la carpeta de spam.",
        textAlign = TextAlign.Center,
    )
    Text(
        state.resendMessage ?: "Si ya usas Google o GitHub, vuelve y elige ese mismo método.",
        style = MaterialTheme.typography.bodySmall,
        color = InkMuted,
        textAlign = TextAlign.Center,
    )
    Button(
        onClick = onResend,
        enabled = !state.isResending,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        colors = ButtonDefaults.buttonColors(containerColor = HeroInk, contentColor = HeroCream),
    ) { Text(if (state.isResending) "Solicitando envío…" else "Reenviar correo") }
    OutlinedButton(
        onClick = { onReturn(false) },
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
    ) { Text("Usar otro método", color = HeroInk) }
    TextButton(onClick = { onReturn(true) }) { Text("Corregir el correo", color = HeroDeepBlue) }
}
