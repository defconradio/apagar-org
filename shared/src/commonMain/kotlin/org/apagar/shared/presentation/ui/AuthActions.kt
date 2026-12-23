package org.apagar.shared.presentation.ui

import androidx.compose.runtime.Immutable
import org.apagar.shared.domain.model.AuthProvider

@Immutable
data class AuthActions(
    val onSignIn: (String, String) -> Unit,
    val onSignUp: (String, String) -> Unit,
    val onLaunchOAuth: (AuthProvider) -> Unit,
    val onResend: () -> Unit,
    val onReturn: () -> Unit,
)
