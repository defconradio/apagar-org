package org.apagar.shared

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.apagar.shared.data.repository.SupabaseAuthRepository
import org.apagar.shared.domain.model.AuthConfig
import org.apagar.shared.domain.model.AuthResult
import org.apagar.shared.domain.model.ResendConfirmationResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Guards the email sign-in contract against the bug that made email login fail while
 * OAuth worked: the password grant response was parsed without checking its HTTP status,
 * so the real Supabase error code was discarded.
 */
class SupabaseAuthRepositoryTest {

    private val config = AuthConfig(
        supabaseUrl = "https://example.supabase.co",
        publishableKey = "sb_publishable_test"
    )

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private fun clientReturning(body: String, status: HttpStatusCode): HttpClient =
        HttpClient(MockEngine {
            respond(
                content = body,
                status = status,
                headers = headersOf(HttpHeaders.ContentType, "application/json")
            )
        }) {
            install(ContentNegotiation) { json(this@SupabaseAuthRepositoryTest.json) }
        }

    private fun capturingClient(
        body: String,
        status: HttpStatusCode,
        captured: MutableList<String>,
        capturedUrls: MutableList<String>? = null,
    ): HttpClient = HttpClient(MockEngine { request ->
        captured.add((request.body as io.ktor.http.content.TextContent).text)
        capturedUrls?.add(request.url.toString())
        respond(
            content = body,
            status = status,
            headers = headersOf(HttpHeaders.ContentType, "application/json")
        )
    }) {
        install(ContentNegotiation) { json(this@SupabaseAuthRepositoryTest.json) }
    }

    @Test
    fun signupSendsPkceChallengeWhenProvided() = runTest {
        val captured = mutableListOf<String>()
        val capturedUrls = mutableListOf<String>()
        val client = capturingClient(
            """{"id":"user-pkce-1","email":"pkce@apagar.org"}""",
            HttpStatusCode.OK,
            captured,
            capturedUrls,
        )

        val result = SupabaseAuthRepository(client, config)
            .signUpWithEmail(
                "pkce@apagar.org",
                "password123",
                "challenge-value",
                "org.apagar://auth/callback",
            )

        assertIs<AuthResult.ConfirmationRequired>(result)
        assertEquals(
            "org.apagar://auth/callback",
            Url(capturedUrls.single()).parameters["redirect_to"],
        )
        // Without these fields GoTrue emits an implicit-flow link that leaks the token
        // through the URL fragment.
        assertTrue(captured.single().contains("\"code_challenge\":\"challenge-value\""))
        assertTrue(captured.single().contains("\"code_challenge_method\":\"s256\""))
    }

    @Test
    fun signupOmitsPkceFieldsWhenNoChallenge() = runTest {
        val captured = mutableListOf<String>()
        val client = capturingClient(
            """{"id":"user-no-pkce","email":"nopkce@apagar.org"}""",
            HttpStatusCode.OK,
            captured
        )

        SupabaseAuthRepository(client, config).signUpWithEmail("nopkce@apagar.org", "password123")

        assertTrue(!captured.single().contains("code_challenge"))
    }

    @Test
    fun emailConfirmationExchangeRetriesUntilAVerifierMatches() = runTest {
        val attempts = mutableListOf<String>()
        val client = HttpClient(MockEngine { request ->
            val body = (request.body as io.ktor.http.content.TextContent).text
            attempts.add(body)
            if (body.contains("correct-verifier")) {
                respond(
                    content = """
                        {
                          "access_token": "jwt-confirmed",
                          "refresh_token": "refresh-confirmed",
                          "user": { "id": "user-confirmed", "email": "confirm@apagar.org" }
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json")
                )
            } else {
                respond(
                    content = """{"code":400,"error_code":"bad_code_verifier","msg":"invalid flow state"}""",
                    status = HttpStatusCode.BadRequest,
                    headers = headersOf(HttpHeaders.ContentType, "application/json")
                )
            }
        }) {
            install(ContentNegotiation) { json(this@SupabaseAuthRepositoryTest.json) }
        }

        val result = SupabaseAuthRepository(client, config).exchangeEmailConfirmationCode(
            authCode = "auth-code-1",
            codeVerifiers = listOf("stale-verifier", "correct-verifier")
        )

        assertIs<AuthResult.Success>(result)
        assertEquals("jwt-confirmed", result.session.accessToken)
        assertEquals(2, attempts.size)
    }

    @Test
    fun emailConfirmationExchangeReportsFailureWhenNoVerifierMatches() = runTest {
        val client = clientReturning(
            """{"code":400,"error_code":"bad_code_verifier","msg":"invalid flow state"}""",
            HttpStatusCode.BadRequest
        )

        val result = SupabaseAuthRepository(client, config).exchangeEmailConfirmationCode(
            authCode = "auth-code-2",
            codeVerifiers = listOf("only-verifier")
        )

        assertIs<AuthResult.Failure>(result)
    }

    @Test
    fun unconfirmedPasswordGrantOffersResendForTheSubmittedAddress() = runTest {
        val client = clientReturning(
            """{"code":400,"error_code":"email_not_confirmed","msg":"Email not confirmed"}""",
            HttpStatusCode.BadRequest
        )

        val result = SupabaseAuthRepository(client, config)
            .signInWithEmail("pending@example.com", "password123")

        assertEquals(AuthResult.ConfirmationRequired("pending@example.com"), result)
        client.close()
    }

    @Test
    fun invalidCredentialsSurfaceTheSupabaseReason() = runTest {
        val client = clientReturning(
            """{"code":400,"error_code":"invalid_credentials","msg":"Invalid login credentials"}""",
            HttpStatusCode.BadRequest
        )

        val result = SupabaseAuthRepository(client, config)
            .signInWithEmail("user@example.com", "wrong-password")

        assertIs<AuthResult.Failure>(result)
        assertEquals("Correo o contraseña incorrectos.", result.message)
        client.close()
    }

    @Test
    fun confirmedEmailSignInReturnsSession() = runTest {
        val client = clientReturning(
            """
            {"access_token":"jwt-token","refresh_token":"refresh-token",
             "user":{"id":"user-1","email":"user@example.com"}}
            """.trimIndent(),
            HttpStatusCode.OK
        )

        val result = SupabaseAuthRepository(client, config)
            .signInWithEmail("user@example.com", "password123")

        assertIs<AuthResult.Success>(result)
        assertEquals("jwt-token", result.session.accessToken)
        assertEquals("user-1", result.session.user?.id)
        client.close()
    }

    @Test
    fun resendConfirmationEmailPostsSignupTypeAndReportsSuccess() = runTest {
        val requests = mutableListOf<HttpRequestData>()
        val client = HttpClient(MockEngine { request ->
            requests += request
            respond(
                content = """{"message_id":"msg-1"}""",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json")
            )
        }) {
            install(ContentNegotiation) { json(this@SupabaseAuthRepositoryTest.json) }
        }

        val result = SupabaseAuthRepository(client, config).resendConfirmationEmail("pending@apagar.org")

        assertEquals(ResendConfirmationResult.Sent, result)
        assertEquals(1, requests.size)
        val request = requests.single()
        assertEquals("https://example.supabase.co/auth/v1/resend", request.url.toString())
        val payload = json.parseToJsonElement(
            (request.body as io.ktor.http.content.TextContent).text
        ) as JsonObject
        assertEquals("signup", payload["type"]?.jsonPrimitive?.content)
        assertEquals("pending@apagar.org", payload["email"]?.jsonPrimitive?.content)
        client.close()
    }

    @Test
    fun resendConfirmationEmailReportsRateLimitDistinctly() = runTest {
        val client = clientReturning(
            """{"code":429,"error_code":"over_email_send_rate_limit","msg":"email rate limit exceeded"}""",
            HttpStatusCode.TooManyRequests
        )

        val result = SupabaseAuthRepository(client, config).resendConfirmationEmail("pending@apagar.org")

        assertEquals(ResendConfirmationResult.RateLimited, result)
        client.close()
    }

    @Test
    fun resendConfirmationEmailReportsRateLimitWhenGoTrueAnswersWithHttp200() = runTest {
        // GoTrue reports the email-send throttle in the body while still answering HTTP 200.
        // Trusting the status first told the user the mail had been resent when none was sent.
        val client = clientReturning(
            """{"code":0,"error_code":"over_email_send_rate_limit","msg":"email rate limit exceeded"}""",
            HttpStatusCode.OK
        )

        val result = SupabaseAuthRepository(client, config).resendConfirmationEmail("pending@apagar.org")

        assertEquals(ResendConfirmationResult.RateLimited, result)
        client.close()
    }

    @Test
    fun signupAcceptsNestedUserWithoutSessionAndPreservesEmail() = runTest {
        val captured = mutableListOf<String>()
        val client = capturingClient(
            """{"user":{"id":"user-nested","email":"person_under@yahoo.com"},"session":null}""",
            HttpStatusCode.OK,
            captured,
        )

        val result = SupabaseAuthRepository(client, config)
            .signUpWithEmail("person_under@yahoo.com", "password123")

        assertIs<AuthResult.ConfirmationRequired>(result)
        assertEquals("person_under@yahoo.com", result.email)
        val payload = json.parseToJsonElement(captured.single()) as JsonObject
        assertEquals("person_under@yahoo.com", payload["email"]?.jsonPrimitive?.content)
        client.close()
    }

    @Test
    fun signupNeverTreatsAnErrorWithAUserIdAsConfirmationSuccess() = runTest {
        val client = clientReturning(
            """{"id":"user-2","error_code":"unexpected_failure","msg":"Error sending confirmation email"}""",
            HttpStatusCode.InternalServerError,
        )

        val result = SupabaseAuthRepository(client, config)
            .signUpWithEmail("new@example.com", "password123")

        assertIs<AuthResult.Failure>(result)
        assertEquals("Error sending confirmation email", result.message)
        client.close()
    }

    @Test
    fun signupNeverTreatsAnHttp200ErrorAsConfirmationSuccess() = runTest {
        val client = clientReturning(
            """{"id":"user-2","error_code":"over_email_send_rate_limit","msg":"email rate limit exceeded"}""",
            HttpStatusCode.OK,
        )

        val result = SupabaseAuthRepository(client, config)
            .signUpWithEmail("new@example.com", "password123")

        assertIs<AuthResult.Failure>(result)
        client.close()
    }

    @Test
    fun signupRequiringEmailConfirmationIsReportedAsConfirmationRequired() = runTest {
        // Supabase returns the created user at the top level with no access token when the
        // project requires email confirmation.
        val client = clientReturning(
            """
            {"id":"user-2","email":"new@example.com","confirmation_sent_at":"2026-12-18T15:00:00Z"}
            """.trimIndent(),
            HttpStatusCode.OK
        )

        val result = SupabaseAuthRepository(client, config)
            .signUpWithEmail("new@example.com", "password123")

        assertIs<AuthResult.ConfirmationRequired>(result)
        assertEquals("new@example.com", result.email)
        client.close()
    }

    @Test
    fun googleSignInRejectedHidesTheSupabaseReason() = runTest {
        val client = clientReturning("""{"msg":"private"}""", HttpStatusCode.Unauthorized)
        val repository = SupabaseAuthRepository(client, config)
        val failure = assertIs<AuthResult.Failure>(repository.signInWithGoogle("test", "nonce"))
        assertTrue(failure.message.contains("rechazó"))
        assertTrue(!failure.message.contains("private"))
        client.close()
    }

    @Test
    fun googleSignInNetworkFailureReportsConnectionProblem() = runTest {
        val client = HttpClient(MockEngine {
            throw io.ktor.utils.io.errors.IOException("private")
        }) {
            install(ContentNegotiation) { json(this@SupabaseAuthRepositoryTest.json) }
        }
        val repository = SupabaseAuthRepository(client, config)
        val failure = assertIs<AuthResult.Failure>(repository.signInWithGoogle("test", "nonce"))
        assertTrue(failure.message.contains("conexión"))
        client.close()
    }
}
