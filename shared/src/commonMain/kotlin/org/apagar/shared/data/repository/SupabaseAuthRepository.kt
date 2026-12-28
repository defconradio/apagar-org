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
import io.ktor.http.HttpStatusCode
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

/**
 * Signup payload. Sending [codeChallenge] makes GoTrue create a PKCE flow state, so the
 * confirmation link returns `?code=` instead of putting the session token in the URL fragment.
 */
@Serializable
private data class SignupRequest(
    val email: String,
    val password: String,
    @SerialName("code_challenge") val codeChallenge: String? = null,
    @SerialName("code_challenge_method") val codeChallengeMethod: String? = null
)

@Serializable
private data class PkceTokenRequest(
    @SerialName("auth_code") val authCode: String,
    @SerialName("code_verifier") val codeVerifier: String
)

@Serializable
private data class GoogleTokenRequest(
    val provider: String,
    @SerialName("id_token") val idToken: String,
    val nonce: String
)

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
 * GoTrue signals an email-send throttle with `over_email_send_rate_limit` (or the shorter
 * `over_email_send_rate`) in the body, and it may do so with an HTTP 200. Older builds used
 * `over_request_email_send_rate_limit`.
 */
private fun SupabaseAuthResponse.isEmailSendRateLimited(): Boolean {
    val code = errorCode ?: return false
    return code.contains("email_send_rate_limit") || code == "over_email_send_rate"
}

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

private const val PKCE_CHALLENGE_METHOD = "s256"

@Suppress("TooManyFunctions")
class SupabaseAuthRepository(
    private val client: HttpClient,
    private val config: AuthConfig
) : AuthRepository {

    override fun isConfigured(): Boolean =
        config.supabaseUrl.isNotBlank() && config.publishableKey.isNotBlank()

    override suspend fun signUpWithEmail(
        email: String,
        password: String,
        codeChallenge: String?,
        redirectTo: String?,
    ): AuthResult {
        if (!isConfigured()) return AuthResult.Failure("Supabase no está configurado")

        return runCatching {
            val redirectQuery = redirectTo
                ?.takeIf { it.isNotBlank() }
                ?.let { "?redirect_to=${it.encodeURLParameter()}" }
                .orEmpty()
            val httpResponse = client.post(
                "${config.supabaseUrl.trimEnd('/')}/auth/v1/signup$redirectQuery"
            ) {
                header("apikey", config.publishableKey)
                contentType(ContentType.Application.Json)
                setBody(
                    SignupRequest(
                        email = email,
                        password = password,
                        codeChallenge = codeChallenge?.takeIf { it.isNotBlank() },
                        codeChallengeMethod = PKCE_CHALLENGE_METHOD
                            .takeIf { !codeChallenge.isNullOrBlank() }
                    )
                )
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
            val payload = httpResponse.body<SupabaseAuthResponse>()
            if (payload.errorCode == "email_not_confirmed") {
                AuthResult.ConfirmationRequired(email)
            } else {
                toAuthResult(httpResponse.status.isSuccess(), payload)
            }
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
                // GoTrue reports the email-send throttle in the body with an HTTP 200, so the
                // error_code has to be inspected before the status is trusted. Checking the
                // status first reported a throttled resend as sent, and the user was told the
                // mail was on its way when no mail had left the platform.
                payload.isEmailSendRateLimited() -> ResendConfirmationResult.RateLimited
                httpResponse.status.isSuccess() -> ResendConfirmationResult.Sent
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

    override suspend fun exchangePkceCode(authCode: String, codeVerifier: String): AuthResult = when {
        !isConfigured() -> AuthResult.Failure("Supabase no está configurado")
        authCode.isBlank() || codeVerifier.isBlank() -> AuthResult.Failure("Código PKCE inválido")
        else -> runCatching {
            val httpResponse = client.post("${config.supabaseUrl.trimEnd('/')}/auth/v1/token?grant_type=pkce") {
                header("apikey", config.publishableKey)
                contentType(ContentType.Application.Json)
                setBody(PkceTokenRequest(authCode = authCode, codeVerifier = codeVerifier))
            }
            toAuthResult(httpResponse.status.isSuccess(), httpResponse.body<SupabaseAuthResponse>())
        }.onFailure { error ->
            if (error is CancellationException) throw error
        }.getOrElse {
            AuthResult.Failure("No se pudo validar el código PKCE")
        }
    }

    override suspend fun signInWithGoogle(idToken: String, nonce: String): AuthResult = when {
        !isConfigured() -> AuthResult.Failure("Supabase no está configurado")
        idToken.isBlank() || nonce.isBlank() -> AuthResult.Failure("Token de Google inválido")
        else -> runCatching {
            val httpResponse = client.post(
                "${config.supabaseUrl.trimEnd('/')}/auth/v1/token?grant_type=id_token"
            ) {
                header("apikey", config.publishableKey)
                contentType(ContentType.Application.Json)
                setBody(GoogleTokenRequest(provider = "google", idToken = idToken, nonce = nonce))
            }
            if (!httpResponse.status.isSuccess()) {
                val reason = when (httpResponse.status) {
                    HttpStatusCode.TooManyRequests ->
                        "Demasiados intentos. Espera un momento y vuelve a intentarlo."
                    HttpStatusCode.BadRequest, HttpStatusCode.Unauthorized, HttpStatusCode.Forbidden ->
                        "El servicio rechazó el acceso con Google. Vuelve a elegir tu cuenta."
                    else -> "No se pudo iniciar sesión con Google. Inténtalo más tarde."
                }
                AuthResult.Failure(reason)
            } else {
                toAuthResult(true, httpResponse.body<SupabaseAuthResponse>())
            }
        }.onFailure { error ->
            if (error is CancellationException) throw error
        }.getOrElse {
            if (it is io.ktor.utils.io.errors.IOException) {
                AuthResult.Failure("No se pudo conectar. Revisa tu conexión y vuelve a intentarlo.")
            } else {
                AuthResult.Failure("No se pudo iniciar sesión con Google")
            }
        }
    }

    override suspend fun deleteAccount(userId: String, accessToken: String): Result<Unit> =
        runCatching {
            require(userId.isNotBlank() && accessToken.isNotBlank())
            val response = client.post("${config.supabaseUrl.trimEnd('/')}/rest/v1/rpc/delete_my_account") {
                header("apikey", config.publishableKey)
                header("Authorization", "Bearer $accessToken")
                contentType(ContentType.Application.Json)
                setBody(mapOf("p_confirm_user_id" to userId))
            }
            check(response.status.isSuccess() && response.body<Boolean>())
        }.onFailure {
            if (it is CancellationException) throw it
        }

    override suspend fun getUser(accessToken: String): AuthResult {
        if (!isConfigured()) return AuthResult.Failure("Supabase no está configurado")

        return runCatching {
            val httpResponse = client.get("${config.supabaseUrl.trimEnd('/')}/auth/v1/user") {
                header("apikey", config.publishableKey)
                header("Authorization", "Bearer $accessToken")
            }
            if (!httpResponse.status.isSuccess()) {
                val rejected = httpResponse.status == HttpStatusCode.Unauthorized ||
                    httpResponse.status == HttpStatusCode.Forbidden
                if (rejected) {
                    AuthResult.Failure(
                        "Vuelve a iniciar sesión para continuar.",
                        sessionRejected = true,
                    )
                } else {
                    AuthResult.Failure("No se pudo verificar la sesión. Inténtalo de nuevo.")
                }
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

    override fun getOAuthLoginUrl(
        provider: String,
        redirectTo: String,
        codeChallenge: String?
    ): String {
        val baseUrl = config.supabaseUrl.trimEnd('/')
        val encodedProvider = provider.encodeURLParameter()
        val encodedRedirect = redirectTo.encodeURLParameter()
        val baseAuthorize = "$baseUrl/auth/v1/authorize?provider=$encodedProvider" +
            "&redirect_to=$encodedRedirect"
        return if (codeChallenge.isNullOrBlank()) {
            baseAuthorize
        } else {
            "$baseAuthorize&code_challenge=${codeChallenge.encodeURLParameter()}&code_challenge_method=s256"
        }
    }

    private fun toSignupResult(
        isSuccess: Boolean,
        response: SupabaseSignupResponse,
        requestedEmail: String
    ): AuthResult {
        val accessToken = response.accessToken
        val hasError = !isSuccess || response.errorCode != null
        if (hasError || accessToken.isNullOrBlank()) {
            // Supabase returns the created user at the top level with no access token when the
            // project requires email confirmation.
            val createdUserId = response.id ?: response.user?.id
            val reason = response.errorDescription ?: response.msg ?: "Supabase rechazó la solicitud"
            return if (!hasError && !createdUserId.isNullOrBlank()) {
                AuthResult.ConfirmationRequired(response.email ?: response.user?.email ?: requestedEmail)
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
