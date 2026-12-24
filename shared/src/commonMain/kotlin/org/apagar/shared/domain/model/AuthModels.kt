package org.apagar.shared.domain.model

import kotlinx.serialization.Serializable

data class AuthConfig(
    val supabaseUrl: String,
    val publishableKey: String
)

data class AuthUser(
    val id: String,
    val email: String?
)

data class AuthSession(
    val accessToken: String,
    val refreshToken: String,
    val user: AuthUser?
)

enum class AuthProvider(val value: String) {
    GOOGLE("google"),
    GITHUB("github")
}

sealed interface AuthResult {
    data class Success(val session: AuthSession) : AuthResult

    /** Signup succeeded but Supabase requires email confirmation before signing in. */
    data class ConfirmationRequired(val email: String) : AuthResult

    data class Failure(val message: String, val sessionRejected: Boolean = false) : AuthResult
}

sealed interface ResendConfirmationResult {
    data object Sent : ResendConfirmationResult

    /** Supabase throttles confirmation emails; the user must wait before retrying. */
    data object RateLimited : ResendConfirmationResult

    data class Failure(val message: String) : ResendConfirmationResult
}

@Serializable
data class SavedAccount(
    val userId: String,
    val email: String,
    val accessToken: String
)

@Serializable
data class AccountStoreState(
    val activeUserId: String? = null,
    val accounts: List<SavedAccount> = emptyList()
)

internal fun AccountStoreState.withoutUser(id: String): AccountStoreState = copy(
    activeUserId = activeUserId?.takeUnless { it == id },
    accounts = accounts.filterNot { it.userId == id }
)
