package org.apagar.shared

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.apagar.shared.data.repository.SupabaseAuthRepository
import org.apagar.shared.domain.model.AuthConfig
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Guards the delete_my_account RPC contract: the confirmed user id travels in the
 * `p_confirm_user_id` body field, and only a literal `true` response counts as deleted.
 */
class DeleteAccountRpcTest {

    private val config = AuthConfig(
        supabaseUrl = "https://example.supabase.co",
        publishableKey = "sb_publishable_test"
    )

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private fun capturingClient(
        body: String,
        status: HttpStatusCode,
        captured: MutableList<HttpRequestData>,
    ): HttpClient = HttpClient(MockEngine { request ->
        captured.add(request)
        respond(
            content = body,
            status = status,
            headers = headersOf(HttpHeaders.ContentType, "application/json")
        )
    }) {
        install(ContentNegotiation) { json(this@DeleteAccountRpcTest.json) }
    }

    @Test
    fun deleteAccountPostsConfirmedUserIdToTheRpc() = runTest {
        val captured = mutableListOf<HttpRequestData>()
        val client = capturingClient("true", HttpStatusCode.OK, captured)
        val repository = SupabaseAuthRepository(client, config)

        val result = repository.deleteAccount("user-1", "session-token")

        assertTrue(result.isSuccess)
        val request = captured.single()
        assertEquals(HttpMethod.Post, request.method)
        assertEquals("/rest/v1/rpc/delete_my_account", request.url.encodedPath)
        assertEquals("sb_publishable_test", request.headers["apikey"])
        assertEquals("Bearer session-token", request.headers["Authorization"])
        val payload = json.parseToJsonElement((request.body as TextContent).text)
        assertEquals("user-1", payload.jsonObject["p_confirm_user_id"]!!.jsonPrimitive.content)
    }

    @Test
    fun deleteAccountFailsWhenTheRpcReturnsFalseOrAnError() = runTest {
        val captured = mutableListOf<HttpRequestData>()
        val falseClient = capturingClient("false", HttpStatusCode.OK, captured)
        val deniedClient = capturingClient("true", HttpStatusCode.Forbidden, captured)

        assertTrue(
            SupabaseAuthRepository(falseClient, config)
                .deleteAccount("user-1", "session-token").isFailure
        )
        assertTrue(
            SupabaseAuthRepository(deniedClient, config)
                .deleteAccount("user-1", "session-token").isFailure
        )
        assertEquals(2, captured.size)
    }
}
