package org.apagar.shared.data.repository

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.encodeURLParameter
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.apagar.shared.domain.model.AuthConfig
import org.apagar.shared.domain.model.AuthResult
import org.apagar.shared.domain.model.AuthSession
import org.apagar.shared.domain.model.AuthUser
import org.apagar.shared.domain.model.ResendConfirmationResult
import org.apagar.shared.domain.repository.AuthRepository

@Serializable
private data class EmailRequest(val email: String, val password: String)

@Serializable
private data class ResendRequest(val type: String, val email: String)

@Serializable
private data class SupabaseAuthResponse(
    @SerialName("access_token") val accessToken: String? = null,
    @SerialName("refresh_token") val refreshToken: String? = null,
    val user: SupabaseUser? = null,
    val code: Int? = null,
    @SerialName("error_code") val errorCode: String? = null,
    @SerialName("error_description") val errorDescription: String? = null,
    val msg: String? = null
)

/**
 * Signup responses differ from token responses: when the project requires email confirmation
 * Supabase returns the created user at the top level (`id`, `email`) with no access token.
 */
@Serializable
private data class SupabaseSignupResponse(
    @SerialName("access_token") val accessToken: String? = null,
    @SerialName("refresh_token") val refreshToken: String? = null,
    val user: SupabaseUser? = null,
    val id: String? = null,
    val email: String? = null,
    @SerialName("error_code") val errorCode: String? = null,
    @SerialName("error_description") val errorDescription: String? = null,
    val msg: String? = null
)

@Serializable
private data class SupabaseUser(val id: String, val email: String? = null)

class SupabaseAuthRepository(
    private val client: HttpClient,
    private val config: AuthConfig
) : AuthRepository {

    override fun isConfigured(): Boolean =
        config.supabaseUrl.isNotBlank() && config.publishableKey.isNotBlank()

    override suspend fun signUpWithEmail(email: String, password: String): AuthResult {
        if (!isConfigured()) return AuthResult.Failure("Supabase no está configurado")

        return runCatching {
            val httpResponse = client.post("${config.supabaseUrl.trimEnd('/')}/auth/v1/signup") {
                header("apikey", config.publishableKey)
                contentType(ContentType.Application.Json)
                setBody(EmailRequest(email, password))
            }
            toSignupResult(httpResponse.status.isSuccess(), httpResponse.body<SupabaseSignupResponse>(), email)
        }.onFailure { error ->
            if (error is CancellationException) throw error
        }.getOrElse {
            AuthResult.Failure("No se pudo crear la cuenta")
        }
    }

    override suspend fun signInWithEmail(email: String, password: String): AuthResult {
        if (!isConfigured()) return AuthResult.Failure("Supabase no está configurado")

        return runCatching {
            val httpResponse = client.post("${config.supabaseUrl.trimEnd('/')}/auth/v1/token?grant_type=password") {
                header("apikey", config.publishableKey)
                contentType(ContentType.Application.Json)
                setBody(EmailRequest(email, password))
            }
            toAuthResult(httpResponse.status.isSuccess(), httpResponse.body<SupabaseAuthResponse>())
        }.onFailure { error ->
            if (error is CancellationException) throw error
        }.getOrElse {
            AuthResult.Failure("No se pudo iniciar sesión")
        }
    }

    override suspend fun resendConfirmationEmail(email: String): ResendConfirmationResult {
        if (!isConfigured()) return ResendConfirmationResult.Failure("Supabase no está configurado")

        return runCatching {
            val httpResponse = client.post("${config.supabaseUrl.trimEnd('/')}/auth/v1/resend") {
                header("apikey", config.publishableKey)
                contentType(ContentType.Application.Json)
                setBody(ResendRequest(type = "signup", email = email))
            }
            val payload = httpResponse.body<SupabaseAuthResponse>()
            when {
                httpResponse.status.isSuccess() -> ResendConfirmationResult.Sent
                payload.errorCode?.startsWith("over_email_send_rate_limit") == true ->
                    ResendConfirmationResult.RateLimited
                else -> ResendConfirmationResult.Failure(
                    friendlyAuthError(payload) ?: "No se pudo reenviar el correo"
                )
            }
        }.onFailure { error ->
            if (error is CancellationException) throw error
        }.getOrElse {
            ResendConfirmationResult.Failure("No se pudo reenviar el correo")
        }
    }

    override suspend fun getUser(accessToken: String): AuthResult {
        if (!isConfigured()) return AuthResult.Failure("Supabase no está configurado")

        return runCatching {
            val httpResponse = client.get("${config.supabaseUrl.trimEnd('/')}/auth/v1/user") {
                header("apikey", config.publishableKey)
                header("Authorization", "Bearer $accessToken")
            }
            if (!httpResponse.status.isSuccess()) {
                AuthResult.Failure("No se pudo verificar la sesión (${httpResponse.status.value})")
            } else {
                val user = httpResponse.body<SupabaseUser>()
                AuthResult.Success(
                    AuthSession(
                        accessToken = accessToken,
                        refreshToken = "",
                        user = AuthUser(user.id, user.email)
                    )
                )
            }
        }.onFailure { error ->
            if (error is CancellationException) throw error
        }.getOrElse {
            AuthResult.Failure("No se pudo verificar la sesión")
        }
    }

    override suspend fun signOut(accessToken: String) {
        if (!isConfigured() || accessToken.isBlank()) return

        runCatching {
            client.post("${config.supabaseUrl.trimEnd('/')}/auth/v1/logout") {
                header("apikey", config.publishableKey)
                header("Authorization", "Bearer $accessToken")
            }
        }.onFailure { error ->
            if (error is CancellationException) throw error
        }
    }

    override fun getOAuthLoginUrl(provider: String, redirectTo: String): String {
        val baseUrl = config.supabaseUrl.trimEnd('/')
        val encodedProvider = provider.encodeURLParameter()
        val encodedRedirect = redirectTo.encodeURLParameter()
        return "$baseUrl/auth/v1/authorize?provider=$encodedProvider&redirect_to=$encodedRedirect"
    }

    private fun toSignupResult(
        isSuccess: Boolean,
        response: SupabaseSignupResponse,
        requestedEmail: String
    ): AuthResult {
        val accessToken = response.accessToken
        if (!isSuccess || accessToken.isNullOrBlank()) {
            // Supabase returns the created user at the top level with no access token when the
            // project requires email confirmation.
            val createdUserId = response.id
            val reason = response.errorDescription ?: response.msg ?: "Supabase rechazó la solicitud"
            return if (!createdUserId.isNullOrBlank()) {
                AuthResult.ConfirmationRequired(response.email ?: requestedEmail)
            } else {
                AuthResult.Failure(reason)
            }
        }

        val signedUpUser = response.user
            ?: response.id?.let { SupabaseUser(id = it, email = response.email) }

        return AuthResult.Success(
            AuthSession(
                accessToken = accessToken,
                refreshToken = response.refreshToken.orEmpty(),
                user = signedUpUser?.let { AuthUser(it.id, it.email) }
            )
        )
    }

    private fun toAuthResult(isSuccess: Boolean, response: SupabaseAuthResponse): AuthResult {
        val accessToken = response.accessToken
        val user = response.user
        if (!isSuccess || accessToken.isNullOrBlank()) {
            val reason = friendlyAuthError(response) ?: "Supabase rechazó la solicitud"
            return AuthResult.Failure(reason)
        }

        return AuthResult.Success(
            AuthSession(
                accessToken = accessToken,
                refreshToken = response.refreshToken.orEmpty(),
                user = user?.let { AuthUser(it.id, it.email) }
            )
        )
    }
}

/**
 * Maps a Supabase `error_code` to an actionable message, falling back to the raw payload text.
 */
private fun friendlyAuthError(response: SupabaseAuthResponse): String? = when (response.errorCode) {
    "email_not_confirmed" -> "Debes confirmar tu correo antes de iniciar sesión. Revisa tu bandeja de entrada."
    "invalid_credentials" -> "Correo o contraseña incorrectos."
    "over_email_send_rate_limit", "over_email_send_rate" ->
        "Demasiados correos enviados. Espera un momento e inténtalo de nuevo."
    "email_address_invalid" -> "El correo electrónico no es válido."
    else -> response.errorDescription ?: response.msg
}
