package org.apagar.shared.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.apagar.shared.domain.model.DownloadOutcome
import org.apagar.shared.domain.model.LlmGenerationResult
import org.apagar.shared.domain.usecase.PrepareLocalInferenceUseCase

/**
 * MVVM state holder for on-device inference. Exposes an immutable [StateFlow] and consumes intent
 * events; it never reaches the network for inference because the underlying engine is local-only.
 */
class LocalInferenceViewModel(
    private val prepareLocalInference: PrepareLocalInferenceUseCase,
) : ViewModel() {

    private val _uiState = MutableStateFlow(LocalInferenceUiState())
    val uiState: StateFlow<LocalInferenceUiState> = _uiState.asStateFlow()

    init {
        refreshSupport()
    }

    fun refreshSupport() {
        viewModelScope.launch {
            val support = prepareLocalInference.support()
            _uiState.update { it.copy(support = support) }
        }
    }

    fun updatePrompt(value: String) {
        _uiState.update { it.copy(prompt = value) }
    }

    fun run() {
        val current = _uiState.value
        if (current.prompt.isBlank() || current.isRunning) return
        viewModelScope.launch {
            _uiState.update { it.copy(isRunning = true, output = null, notice = null) }
            val result = prepareLocalInference(current.prompt)
            _uiState.update { state ->
                when (result) {
                    is LlmGenerationResult.Success ->
                        state.copy(isRunning = false, output = result.text, notice = null)

                    LlmGenerationResult.ModelUnavailable -> state.copy(
                        isRunning = false,
                        output = null,
                        notice = state.support.summary,
                    )

                    is LlmGenerationResult.PromptTooLong -> state.copy(
                        isRunning = false,
                        output = null,
                        notice = tooLongMessage(result.estimatedTokens, result.budget),
                    )

                    is LlmGenerationResult.Failed ->
                        state.copy(isRunning = false, output = null, notice = result.message)
                }
            }
        }
    }

    fun downloadModel() {
        if (_uiState.value.isDownloading) return
        viewModelScope.launch {
            _uiState.update { it.copy(isDownloading = true, downloadProgress = 0f, notice = null) }
            val outcome = prepareLocalInference.downloadModel { fraction ->
                _uiState.update { it.copy(downloadProgress = fraction) }
            }
            _uiState.update { it.copy(isDownloading = false, downloadProgress = null) }
            when (outcome) {
                DownloadOutcome.Completed -> refreshSupport()
                DownloadOutcome.NotAvailable -> _uiState.update {
                    it.copy(notice = "La descarga del modelo local no está disponible aquí.")
                }
                is DownloadOutcome.Failed -> _uiState.update { it.copy(notice = outcome.message) }
            }
        }
    }

    private fun tooLongMessage(estimatedTokens: Int, budget: Int): String =
        "El texto es demasiado largo para el modelo local " +
            "($estimatedTokens tokens estimados, máximo $budget). " +
            "Reduce tu problema y vuelve a intentar."
}
