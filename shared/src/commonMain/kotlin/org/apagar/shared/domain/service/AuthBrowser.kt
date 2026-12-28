package org.apagar.shared.domain.service

import org.apagar.shared.domain.model.AccountStoreState
import org.apagar.shared.domain.model.SavedAccount

expect fun launchAuthRedirect(url: String): Boolean
expect fun getBrowserOrigin(): String
expect fun readAuthCallbackAccessToken(): String?
expect fun saveAuthAccessToken(token: String)
expect fun clearAuthAccessToken()
expect fun loadAccountStore(): AccountStoreState
expect fun saveAccountSession(account: SavedAccount): AccountStoreState
expect fun switchActiveAccount(userId: String): AccountStoreState
expect fun signOutActiveAccount(): AccountStoreState
expect fun removeSavedAccount(userId: String): AccountStoreState
expect fun addBrowserPopStateListener(onPopState: () -> Unit): () -> Unit
expect fun pushBrowserHistoryState(route: String)
expect fun replaceBrowserHistoryState(route: String)

/** Reads a Supabase confirmation-link error (`#error_code=otp_expired`) and clears it from the URL. */
expect fun readAuthCallbackError(): AuthCallbackError?

data class PkceChallenge(
    val codeVerifier: String,
    val codeChallenge: String,
)

data class PkceCallback(
    val authCode: String,
    val codeVerifier: String,
    /** True when the verifier came from the email-confirmation store rather than an OAuth flow. */
    val isEmailConfirmation: Boolean = false,
)

/** Builds a PKCE S256 verifier/challenge pair, persisting the verifier for the callback. */
expect suspend fun createPkceChallenge(): PkceChallenge?

/** Reads a PKCE authorization code from the callback URL, if one is present. */
expect fun readAuthCallbackPkceCode(): PkceCallback?
expect fun addAuthCallbackListener(
    awaitingEmail: () -> String?,
    onToken: (String) -> Unit,
): () -> Unit
expect fun addPkceCallbackListener(onCallback: (PkceCallback) -> Unit): () -> Unit
expect fun addAuthErrorListener(onError: (AuthCallbackError) -> Unit): () -> Unit

/**
 * Persists the PKCE verifier for an email-confirmation flow so the callback can exchange the
 * returned `?code=` for a session, even when the link is opened in a different browser tab.
 */
expect fun saveEmailConfirmationVerifier(email: String, codeVerifier: String)

/** Every verifier still awaiting confirmation, newest first. */
expect fun loadEmailConfirmationVerifiers(): List<String>

/** Drops every stored email-confirmation verifier for [email]. */
expect fun clearEmailConfirmationVerifiers(email: String)

data class AuthCallbackError(
    val code: String,
    val description: String?,
) {
    /** Human-readable explanation for a confirmation link that could not be applied. */
    fun userMessage(): String = when (code) {
        "otp_expired" ->
            "El enlace venció o ya se usó. Inicia sesión para solicitar otro si aún lo necesitas."
        "access_denied" ->
            "Se canceló el acceso. Puedes volver a intentarlo."
        "missing_verifier" ->
            "No pudimos completar el acceso. Vuelve a intentarlo desde el mismo navegador y sitio donde empezaste."
        else -> description ?: "No se pudo confirmar el correo."
    }
}
