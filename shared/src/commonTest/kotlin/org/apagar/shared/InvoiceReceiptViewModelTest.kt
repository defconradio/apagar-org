package org.apagar.shared

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.apagar.shared.domain.model.CountryDebtProfile
import org.apagar.shared.domain.model.DebtInvoice
import org.apagar.shared.domain.repository.InvoiceRepository
import org.apagar.shared.presentation.InvoiceReceiptViewModel
import org.apagar.shared.presentation.InvoiceSaveState
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class InvoiceReceiptViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val receipt = DebtInvoice(
        invoiceId = "first",
        invoiceNumber = "VE-2026-1234",
        country = CountryDebtProfile("VE", "Venezuela", "", 100.0, 10L, 0.5, "test", 2026),
        basePerCapitaUsd = 10.0,
        lineItems = emptyList(),
        totalPayableUsd = 10.0,
        monthlyInstallment40YearsUsd = 0.02,
    )
    private val saves = mutableListOf<String>()
    private val repository = object : InvoiceRepository {
        override suspend fun getLatestInvoice(accessToken: String): Result<DebtInvoice?> {
            if (accessToken == "old") delay(500)
            return Result.success(receipt.copy(invoiceId = accessToken))
        }

        override suspend fun saveInvoice(invoice: DebtInvoice, accessToken: String): Result<Unit> {
            saves.add(invoice.invoiceId)
            delay(100)
            return Result.success(Unit)
        }
    }

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun lateResponseCannotReplaceTheNewAccountsReceipt() = runTest(dispatcher) {
        val model = InvoiceReceiptViewModel(repository)
        model.loadLatestInvoice("old")
        runCurrent()
        model.loadLatestInvoice("new")
        advanceUntilIdle()
        assertEquals("new", model.latestInvoice.value?.invoiceId)
        assertFalse(model.isLoadingLatestInvoice.value)
    }

    @Test
    fun signOutDuringSaveLeavesAnEmptyReceipt() = runTest(dispatcher) {
        val model = InvoiceReceiptViewModel(repository)
        model.saveForAuthenticatedUser(receipt, "old")
        runCurrent()
        model.clearLatestInvoice()
        advanceUntilIdle()
        assertNull(model.latestInvoice.value)
        assertEquals(InvoiceSaveState.Idle, model.saveState.value)
    }

    @Test
    fun duplicateEventsAreIgnoredButEqualDisplayNumbersAreNot() = runTest(dispatcher) {
        val model = InvoiceReceiptViewModel(repository)
        model.loadLatestInvoice("old")
        runCurrent()
        repeat(2) { model.saveForAuthenticatedUser(receipt, "old") }
        advanceUntilIdle()
        assertEquals(receipt, model.latestInvoice.value)
        model.saveForAuthenticatedUser(receipt.copy(invoiceId = "second"), "old")
        advanceUntilIdle()
        assertEquals(listOf("first", "second"), saves)
        assertEquals(InvoiceSaveState.Saved, model.saveState.value)
    }
}
