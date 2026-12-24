package org.apagar.shared.domain.repository

import org.apagar.shared.domain.model.AuthResult
import org.apagar.shared.domain.model.ResendConfirmationResult

@Suppress("TooManyFunctions")
interface AuthRepository {
    /**
     * Registers a new account. [codeChallenge] is the PKCE S256 challenge; when present the
     * confirmation link returns an authorization code instead of a session in the URL fragment.
     */
    suspend fun signUpWithEmail(
        email: String,
        password: String,
        codeChallenge: String? = null,
        redirectTo: String? = null,
    ): AuthResult
    suspend fun signInWithEmail(email: String, password: String): AuthResult

    /** Resends the signup confirmation email. Returns [ResendConfirmationResult]. */
    suspend fun resendConfirmationEmail(email: String): ResendConfirmationResult =
        ResendConfirmationResult.Failure("No soportado")

    suspend fun exchangePkceCode(authCode: String, codeVerifier: String): AuthResult =
        AuthResult.Failure("PKCE no está soportado")

    /**
     * Completes an email confirmation by trying each candidate verifier until one matches the
     * server-side flow state. GoTrue keeps one flow state per user, so older verifiers can be
     * stale and must be skipped rather than fail the whole confirmation.
     */
    suspend fun exchangeEmailConfirmationCode(
        authCode: String,
        codeVerifiers: List<String>
    ): AuthResult {
        var lastFailure = AuthResult.Failure("No se pudo validar el código PKCE")
        for (verifier in codeVerifiers) {
            val result = exchangePkceCode(authCode, verifier)
            if (result is AuthResult.Success) return result
            if (result is AuthResult.Failure) lastFailure = result
        }
        return lastFailure
    }

    /** Exchanges a Google ID token + nonce for a session via GoTrue's `id_token` grant. */
    suspend fun signInWithGoogle(idToken: String, nonce: String): AuthResult =
        AuthResult.Failure("Inicio de sesión con Google no soportado")

    /** Permanently deletes the confirmed user's account and data via the `delete_my_account` RPC. */
    suspend fun deleteAccount(userId: String, accessToken: String): Result<Unit> =
        Result.failure(UnsupportedOperationException())

    suspend fun getUser(accessToken: String): AuthResult
    suspend fun signOut(accessToken: String) = Unit
    fun getOAuthLoginUrl(provider: String, redirectTo: String, codeChallenge: String? = null): String
    fun isConfigured(): Boolean
}
