package org.apagar.shared.data.repository

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import org.apagar.shared.data.remote.dto.CreateInvoiceDto
import org.apagar.shared.data.remote.dto.SavedInvoiceDto
import org.apagar.shared.data.remote.dto.toCreateInvoiceDto
import org.apagar.shared.data.remote.dto.toDomain
import org.apagar.shared.domain.model.AuthConfig
import org.apagar.shared.domain.model.DebtInvoice
import org.apagar.shared.domain.repository.InvoiceRepository

/**
 * Talks to the `apagar-invoice` Edge Function instead of PostgREST directly, so the service-role
 * key stays server-side and the client only ever presents the user's own JWT.
 */
class SupabaseInvoiceRepository(
    private val client: HttpClient,
    private val config: AuthConfig
) : InvoiceRepository {

    private val functionUrl: String
        get() = "${config.supabaseUrl.trimEnd('/')}/functions/v1/$FUNCTION_SLUG"

    override suspend fun saveInvoice(invoice: DebtInvoice, accessToken: String): Result<Unit> = runCatching {
        check(config.supabaseUrl.isNotBlank() && config.publishableKey.isNotBlank()) {
            "Supabase no está configurado"
        }
        val response = client.post(functionUrl) {
            header("apikey", config.publishableKey)
            header("Authorization", "Bearer $accessToken")
            contentType(ContentType.Application.Json)
            setBody(SaveInvoiceRequest(action = ACTION_SAVE, invoice = invoice.toCreateInvoiceDto()))
        }

        requireHttpSuccess(
            isSuccess = response.status.isSuccess(),
            statusCode = response.status.value,
            fallbackMessage = "Supabase no pudo guardar la factura.",
        )
    }.onFailure { error ->
        if (error is CancellationException) throw error
    }

    override suspend fun getLatestInvoice(accessToken: String): Result<DebtInvoice?> = runCatching {
        check(config.supabaseUrl.isNotBlank() && config.publishableKey.isNotBlank()) {
            "Supabase no está configurado"
        }
        val response = client.post(functionUrl) {
            header("apikey", config.publishableKey)
            header("Authorization", "Bearer $accessToken")
            contentType(ContentType.Application.Json)
            setBody(LatestInvoiceRequest(action = ACTION_LATEST))
        }

        requireHttpSuccess(
            isSuccess = response.status.isSuccess(),
            statusCode = response.status.value,
            fallbackMessage = "Supabase no pudo cargar la factura.",
        )

        response.body<LatestInvoiceResponse>().invoice?.toDomain()
    }.onFailure { error ->
        if (error is CancellationException) throw error
    }

    // `action` has no default: kotlinx.serialization omits defaulted properties, which would drop
    // the discriminator the Edge Function routes on.
    @Serializable
    private data class SaveInvoiceRequest(val action: String, val invoice: CreateInvoiceDto)

    @Serializable
    private data class LatestInvoiceRequest(val action: String)

    @Serializable
    private data class LatestInvoiceResponse(val invoice: SavedInvoiceDto? = null)

    private companion object {
        const val FUNCTION_SLUG = "apagar-invoice"
        const val ACTION_SAVE = "save_invoice"
        const val ACTION_LATEST = "latest_invoice"
    }
}
