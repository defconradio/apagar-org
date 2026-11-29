package org.apagar.shared.domain.model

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
    data class Failure(val message: String) : AuthResult
}
