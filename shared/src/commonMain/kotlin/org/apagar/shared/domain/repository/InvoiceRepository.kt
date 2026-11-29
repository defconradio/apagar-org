package org.apagar.shared.domain.repository

import org.apagar.shared.domain.model.DebtInvoice

interface InvoiceRepository {
    suspend fun saveInvoice(invoice: DebtInvoice, accessToken: String): Result<Unit>
    suspend fun getLatestInvoice(accessToken: String): Result<DebtInvoice?>
}
