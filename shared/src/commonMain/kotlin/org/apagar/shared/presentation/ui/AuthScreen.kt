package org.apagar.shared.presentation.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.apagar.shared.domain.model.AuthProvider
import org.apagar.shared.presentation.AuthUiState
import org.apagar.shared.presentation.ui.theme.HeroCream
import org.apagar.shared.presentation.ui.theme.HeroDeepBlue
import org.apagar.shared.presentation.ui.theme.HeroInk
import org.apagar.shared.presentation.ui.theme.InkMuted
import org.apagar.shared.resources.Res
import org.apagar.shared.resources.github
import org.apagar.shared.resources.google
import org.jetbrains.compose.resources.painterResource

@Suppress("FunctionNaming")
@Composable
fun AuthScreen(
    authState: AuthUiState,
    actions: AuthActions,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val form = remember { EmailFormState() }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = modifier.imePadding().padding(16.dp).widthIn(max = 420.dp).fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = HeroCream,
            contentColor = HeroInk,
            border = BorderStroke(2.dp, HeroInk),
        ) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                when (authState) {
                    is AuthUiState.AwaitingEmailConfirmation -> EmailConfirmationScreen(
                        state = authState,
                        onResend = actions.onResend,
                        onContinue = { form.finishConfirmation(authState.email, actions) },
                        onReturn = { signUp ->
                            form.email = authState.email
                            form.selectMode(signUp)
                            actions.onReturn()
                        },
                    )
                    is AuthUiState.Connecting -> ProviderProgress(authState.provider, actions.onReturn)
                    AuthUiState.Loading -> AuthProgress("Comprobando tus datos…")
                    else -> {
                        ProviderOptions(actions.onLaunchOAuth)
                        EmailAccessForm(form, actions, (authState as? AuthUiState.Error)?.message)
                    }
                }
                TextButton(onClick = onClose) {
                    val guest = authState is AuthUiState.SignedOut
                    Text(if (guest) "Continuar sin cuenta" else "Cerrar", color = InkMuted)
                }
            }
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun ProviderOptions(onLaunch: (AuthProvider) -> Unit) {
    Text("Tu cuenta", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
    Text(
        "Guarda tu factura y consúltala desde cualquier dispositivo.",
        style = MaterialTheme.typography.bodyMedium,
        textAlign = TextAlign.Center,
        color = InkMuted,
    )
    ProviderButton(AuthProvider.GOOGLE, onLaunch)
    ProviderButton(AuthProvider.GITHUB, onLaunch)
    Text(
        "Si es tu primera vez, crearemos tu cuenta al continuar.",
        style = MaterialTheme.typography.bodySmall,
        textAlign = TextAlign.Center,
        color = InkMuted,
    )
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        HorizontalDivider(Modifier.weight(1f), color = InkMuted)
        Text("o usa tu correo", style = MaterialTheme.typography.labelMedium)
        HorizontalDivider(Modifier.weight(1f), color = InkMuted)
    }
}

private val AuthProvider.label: String
    get() = when (this) {
        AuthProvider.GOOGLE -> "Google"
        AuthProvider.GITHUB -> "GitHub"
    }

@Suppress("FunctionNaming")
@Composable
private fun ProviderButton(provider: AuthProvider, onLaunch: (AuthProvider) -> Unit) {
    val google = provider == AuthProvider.GOOGLE
    Button(
        onClick = { onLaunch(provider) },
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, if (google) InkMuted else HeroInk),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (google) Color.White else HeroInk,
            contentColor = if (google) HeroInk else Color.White,
        ),
    ) {
        Image(
            painter = painterResource(if (google) Res.drawable.google else Res.drawable.github),
            contentDescription = null,
            colorFilter = if (google) null else ColorFilter.tint(Color.White),
            modifier = Modifier.size(20.dp),
        )
        Text("Continuar con ${provider.label}", Modifier.padding(start = 10.dp), fontWeight = FontWeight.Bold)
    }
}

@Suppress("FunctionNaming")
@Composable
private fun ProviderProgress(provider: AuthProvider, onReturn: () -> Unit) {
    AuthProgress("Continúa con ${provider.label}")
    Text("Al terminar, volverás a la app con tu sesión iniciada.", textAlign = TextAlign.Center)
    TextButton(onClick = onReturn) { Text("Usar otro método", color = HeroDeepBlue) }
}

@Suppress("FunctionNaming")
@Composable
private fun AuthProgress(label: String) {
    CircularProgressIndicator(modifier = Modifier.size(30.dp), color = HeroDeepBlue)
    Text(label, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
}
