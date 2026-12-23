package org.apagar.shared.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.apagar.shared.domain.model.DebtInvoice
import org.apagar.shared.domain.repository.InvoiceRepository

sealed interface InvoiceSaveState {
    data object Idle : InvoiceSaveState
    data object Saving : InvoiceSaveState
    data object Saved : InvoiceSaveState
    data class Error(val message: String) : InvoiceSaveState
}

class InvoiceReceiptViewModel(
    private val repository: InvoiceRepository,
) : ViewModel() {
    private val _saveState = MutableStateFlow<InvoiceSaveState>(InvoiceSaveState.Idle)
    val saveState: StateFlow<InvoiceSaveState> = _saveState.asStateFlow()
    private var pendingInvoiceId: String? = null
    private var saveJob: Job? = null
    private var loadJob: Job? = null
    private val _latestInvoice = MutableStateFlow<DebtInvoice?>(null)
    val latestInvoice: StateFlow<DebtInvoice?> = _latestInvoice.asStateFlow()
    private val _isLoadingLatestInvoice = MutableStateFlow(false)
    val isLoadingLatestInvoice: StateFlow<Boolean> = _isLoadingLatestInvoice.asStateFlow()

    fun saveForAuthenticatedUser(invoice: DebtInvoice, accessToken: String?) {
        val token = accessToken?.trim().orEmpty()
        if (token.isEmpty()) {
            _saveState.update { InvoiceSaveState.Idle }
            return
        }
        if (pendingInvoiceId == invoice.invoiceId) return
        if (_latestInvoice.value?.invoiceId == invoice.invoiceId) {
            _saveState.update { InvoiceSaveState.Saved }
            return
        }

        // A late "latest" response must not replace the newly generated receipt.
        loadJob?.cancel()
        _isLoadingLatestInvoice.value = false
        saveJob?.cancel()
        pendingInvoiceId = invoice.invoiceId
        _saveState.value = InvoiceSaveState.Saving
        saveJob = viewModelScope.launch {
            val result = repository.saveInvoice(invoice, token)
            ensureActive()
            pendingInvoiceId = null
            result
                .onSuccess {
                    _saveState.update { InvoiceSaveState.Saved }
                    _latestInvoice.value = invoice
                }
                .onFailure { error ->
                    _saveState.update {
                        InvoiceSaveState.Error(error.message ?: "No se pudo guardar la factura")
                    }
                }
        }
    }

    fun loadLatestInvoice(accessToken: String?) {
        clearLatestInvoice()
        val token = accessToken?.trim().orEmpty()
        if (token.isEmpty()) return
        _isLoadingLatestInvoice.update { true }
        loadJob = viewModelScope.launch {
            val result = repository.getLatestInvoice(token)
            ensureActive()
            _latestInvoice.value = result.getOrNull()
            _isLoadingLatestInvoice.value = false
        }
    }

    fun clearLatestInvoice() {
        loadJob?.cancel()
        saveJob?.cancel()
        pendingInvoiceId = null
        _saveState.update { InvoiceSaveState.Idle }
        _isLoadingLatestInvoice.update { false }
        _latestInvoice.update { null }
    }
}
