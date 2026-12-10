package org.apagar.shared

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestData
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.apagar.shared.data.repository.SupabaseInvoiceRepository
import org.apagar.shared.domain.model.AuthConfig
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Guards the Edge Function contract: the client must never fall back to PostgREST, and the
 * `latest_invoice` request must actually carry its action discriminator.
 */
class SupabaseInvoiceRepositoryTest {

    private val config = AuthConfig(
        supabaseUrl = "https://example.supabase.co",
        publishableKey = "sb_publishable_test"
    )

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private fun clientCapturing(
        requests: MutableList<HttpRequestData>,
        body: String,
        status: HttpStatusCode = HttpStatusCode.OK
    ): HttpClient = HttpClient(MockEngine { request ->
        requests += request
        respond(
            content = body,
            status = status,
            headers = headersOf(HttpHeaders.ContentType, "application/json")
        )
    }) {
        install(ContentNegotiation) { json(this@SupabaseInvoiceRepositoryTest.json) }
    }

    @Test
    fun latestInvoicePostsToEdgeFunctionWithActionDiscriminator() = runTest {
        val requests = mutableListOf<HttpRequestData>()
        val client = clientCapturing(requests, """{"invoice":null}""")

        val result = SupabaseInvoiceRepository(client, config).getLatestInvoice("user-jwt")

        assertTrue(result.isSuccess, "expected success, was $result")
        assertEquals(1, requests.size)
        val request = requests.single()
        assertEquals(
            "https://example.supabase.co/functions/v1/apagar-invoice",
            request.url.toString()
        )
        assertEquals("Bearer user-jwt", request.headers[HttpHeaders.Authorization])
        assertEquals("sb_publishable_test", request.headers["apikey"])

        val payload = json.parseToJsonElement(
            (request.body as io.ktor.http.content.TextContent).text
        ) as JsonObject
        assertEquals("latest_invoice", payload["action"]?.jsonPrimitive?.content)
        client.close()
    }

    @Test
    fun latestInvoiceMapsEnvelopePayload() = runTest {
        val client = clientCapturing(
            mutableListOf(),
            """
            {"invoice":{"invoice_id":"inv-1","invoice_number":"VE-2026-8334","country_code":"VE",
            "country_name_es":"Venezuela","base_per_capita_usd":1.5,"line_items":[],
            "total_payable_usd":10.0,"monthly_installment_40_years_usd":0.5}}
            """.trimIndent()
        )

        val invoice = SupabaseInvoiceRepository(client, config).getLatestInvoice("jwt").getOrNull()

        assertNotNull(invoice)
        assertEquals("inv-1", invoice.invoiceId)
        assertEquals("VE-2026-8334", invoice.invoiceNumber)
        assertEquals("VE", invoice.country.code)
        client.close()
    }

    @Test
    fun saveInvoicePostsInvoiceUnderEdgeFunction() = runTest {
        val requests = mutableListOf<HttpRequestData>()
        val client = clientCapturing(requests, """{"saved":true,"duplicate":false}""")

        val invoice = org.apagar.shared.domain.model.DebtInvoice(
            invoiceId = "inv-9",
            invoiceNumber = "VE-2026-9999",
            country = org.apagar.shared.domain.model.CountryDebtProfile(
                code = "VE",
                nameEs = "Venezuela",
                flagEmoji = "",
                totalDebtUsd = 0.0,
                totalPopulation = 0,
                activeTaxpayerRatio = 0.0,
                dataSourceNoteEs = "",
                lastUpdatedYear = 0
            ),
            basePerCapitaUsd = 1.5,
            lineItems = emptyList(),
            totalPayableUsd = 10.0,
            monthlyInstallment40YearsUsd = 0.5
        )

        val result = SupabaseInvoiceRepository(client, config).saveInvoice(invoice, "jwt")

        assertTrue(result.isSuccess, "expected success, was $result")
        val payload = json.parseToJsonElement(
            (requests.single().body as io.ktor.http.content.TextContent).text
        ) as JsonObject
        assertEquals("save_invoice", payload["action"]?.jsonPrimitive?.content)
        assertEquals(
            "inv-9",
            (payload["invoice"] as JsonObject)["invoice_id"]?.jsonPrimitive?.content
        )
        client.close()
    }

    @Test
    fun serverErrorSurfacesAsFailure() = runTest {
        val client = clientCapturing(
            mutableListOf(),
            """{"error":"Invalid or expired session"}""",
            HttpStatusCode.Unauthorized
        )

        val result = SupabaseInvoiceRepository(client, config).getLatestInvoice("expired")

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("401") == true)
        client.close()
    }
}
