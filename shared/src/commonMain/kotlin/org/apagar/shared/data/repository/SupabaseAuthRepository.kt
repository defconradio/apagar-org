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
import kotlinx.serialization.Serializable
import org.apagar.shared.domain.model.AuthConfig
import org.apagar.shared.domain.model.AuthResult
import org.apagar.shared.domain.model.AuthSession
import org.apagar.shared.domain.model.AuthUser
import org.apagar.shared.domain.repository.AuthRepository

@Serializable
private data class EmailRequest(val email: String, val password: String)

@Serializable
private data class SupabaseAuthResponse(
    val access_token: String? = null,
    val refresh_token: String? = null,
    val user: SupabaseUser? = null,
    val error_description: String? = null,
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
            toAuthResult(httpResponse.status.isSuccess(), httpResponse.body<SupabaseAuthResponse>())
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

    private fun toAuthResult(isSuccess: Boolean, response: SupabaseAuthResponse): AuthResult {
        val accessToken = response.access_token
        val user = response.user
        if (!isSuccess || accessToken.isNullOrBlank()) {
            val reason = response.error_description ?: response.msg ?: "Supabase rechazó la solicitud"
            return AuthResult.Failure(reason)
        }

        return AuthResult.Success(
            AuthSession(
                accessToken = accessToken,
                refreshToken = response.refresh_token.orEmpty(),
                user = user?.let { AuthUser(it.id, it.email) }
            )
        )
    }
}
