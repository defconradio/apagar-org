package org.apagar.shared.data.repository

import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import org.apagar.shared.data.remote.dto.toCreateInvoiceDto
import org.apagar.shared.domain.model.AuthConfig
import org.apagar.shared.domain.model.DebtInvoice
import org.apagar.shared.domain.repository.InvoiceRepository

class SupabaseInvoiceRepository(
    private val client: HttpClient,
    private val config: AuthConfig
) : InvoiceRepository {

    override suspend fun saveInvoice(invoice: DebtInvoice, accessToken: String): Result<Unit> = runCatching {
        val response = client.post("${config.supabaseUrl.trimEnd('/')}/rest/v1/invoices") {
            header("apikey", config.publishableKey)
            header("Authorization", "Bearer $accessToken")
            header("Prefer", "resolution=ignore-duplicates")
            contentType(ContentType.Application.Json)
            setBody(invoice.toCreateInvoiceDto())
        }

        if (!response.status.isSuccess()) {
            val details = response.bodyAsText()
            error("Supabase no pudo guardar la factura (${response.status.value}): $details")
        }
    }
}
