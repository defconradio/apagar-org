package org.apagar.shared.domain.repository

import org.apagar.shared.domain.model.AuthResult
import org.apagar.shared.domain.model.ResendConfirmationResult

interface AuthRepository {
    suspend fun signUpWithEmail(email: String, password: String): AuthResult
    suspend fun signInWithEmail(email: String, password: String): AuthResult

    /** Resends the signup confirmation email. Returns [ResendConfirmationResult]. */
    suspend fun resendConfirmationEmail(email: String): ResendConfirmationResult =
        ResendConfirmationResult.Failure("No soportado")

    suspend fun getUser(accessToken: String): AuthResult
    suspend fun signOut(accessToken: String) = Unit
    fun getOAuthLoginUrl(provider: String, redirectTo: String): String
    fun isConfigured(): Boolean
}
