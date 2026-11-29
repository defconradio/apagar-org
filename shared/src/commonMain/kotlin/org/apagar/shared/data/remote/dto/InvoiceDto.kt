package org.apagar.shared.data.remote.dto

import kotlinx.serialization.Serializable
import org.apagar.shared.domain.model.DebtInvoice

@Serializable
data class InvoiceLineItemDto(
    val description_es: String,
    val percentage_change: Int,
    val amount_usd: Double
)

@Serializable
data class CreateInvoiceDto(
    val invoice_number: String,
    val country_code: String,
    val country_name_es: String,
    val base_per_capita_usd: Double,
    val line_items: List<InvoiceLineItemDto>,
    val total_payable_usd: Double,
    val monthly_installment_40_years_usd: Double
)

fun DebtInvoice.toCreateInvoiceDto(): CreateInvoiceDto = CreateInvoiceDto(
    invoice_number = invoiceNumber,
    country_code = country.code,
    country_name_es = country.nameEs,
    base_per_capita_usd = basePerCapitaUsd,
    line_items = lineItems.map { item ->
        InvoiceLineItemDto(
            description_es = item.descriptionEs,
            percentage_change = item.percentageChange,
            amount_usd = item.amountUsd
        )
    },
    total_payable_usd = totalPayableUsd,
    monthly_installment_40_years_usd = monthlyInstallment40YearsUsd
)
