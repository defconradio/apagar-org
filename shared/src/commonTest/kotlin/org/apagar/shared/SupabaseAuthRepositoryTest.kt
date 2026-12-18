package org.apagar.shared

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.apagar.shared.data.repository.SupabaseAuthRepository
import org.apagar.shared.domain.model.AuthConfig
import org.apagar.shared.domain.model.AuthResult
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

    @Test
    fun unconfirmedEmailSurfacesConfirmationMessageInsteadOfGenericRejection() = runTest {
        val client = clientReturning(
            """{"code":400,"error_code":"email_not_confirmed","msg":"Email not confirmed"}""",
            HttpStatusCode.BadRequest
        )

        val result = SupabaseAuthRepository(client, config)
            .signInWithEmail("pending@example.com", "password123")

        assertIs<AuthResult.Failure>(result)
        assertTrue(
            result.message.contains("confirm", ignoreCase = true),
            "expected a confirmation-required message, was: ${result.message}"
        )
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
        assertEquals("Invalid login credentials", result.message)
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
}
