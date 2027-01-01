package org.apagar.shared.presentation

import org.apagar.shared.domain.model.DeviceSupport
import org.apagar.shared.domain.model.EngineAvailability
import org.apagar.shared.domain.model.InferenceMetrics
import org.apagar.shared.domain.model.LocalModelMenu
import org.apagar.shared.domain.service.ModelDownloadProgress
import org.apagar.shared.domain.usecase.PrepareLocalInferenceUseCase

/** Sender role for a message in the on-device chat feed. */
enum class ChatRole {
    USER,
    ASSISTANT,
}

enum class ModelLoadState { IDLE, LOADING, READY, FAILED }

/** One message bubble in the local-only AI chat history. */
data class ChatMessage(
    val id: Long,
    val role: ChatRole,
    val text: String,
    val isStreaming: Boolean = false,
    /** Measured cost of the generation that produced this message, when known. */
    val metrics: InferenceMetrics? = null,
    /**
     * Name of the model that produced this message, so the bubble says which runtime answered
     * instead of naming one fixed model.
     */
    val modelName: String? = null,
)

/**
 * State for the local-only inference chat screen. [support] carries the user-facing availability
 * summary and whether a download can be triggered; [messages] holds the conversation history;
 * [notice] carries an actionable message for non-success outcomes (model unavailable, prompt over
 * budget, failure).
 */
data class LocalInferenceUiState(
    val support: DeviceSupport = DeviceSupport(
        availability = EngineAvailability.UNAVAILABLE,
        summary = "Comprobando disponibilidad del modelo local…",
    ),
    val prompt: String = "",
    val voice: VoiceState? = null,
    val globalPrompt: String = "",
    val historyLimit: Int? = null,
    val messages: List<ChatMessage> = emptyList(),
    val isRunning: Boolean = false,
    val isDownloading: Boolean = false,
    val batchProgress: ModelDownloadProgress? = null,
    val isDeleting: Boolean = false,
    val downloadProgress: Float? = null,
    val notice: String? = null,
    val tokenBudget: Int = PrepareLocalInferenceUseCase.DEFAULT_TOKEN_BUDGET,
    val isSwitching: Boolean = false,
    val pendingModelId: String? = null,
    val modelLoad: ModelLoadState = ModelLoadState.IDLE,
    val includeVoice: Boolean = false,
    /** Name of the model that is answering, shown in the chat bubbles. */
    val activeModelName: String? = null,
    /** The models the user can choose from, and the one that is pinned. */
    val modelMenu: LocalModelMenu = LocalModelMenu(),
) {
    val isPreparing: Boolean get() = modelLoad == ModelLoadState.LOADING
    val isInstallingVoice: Boolean get() = includeVoice && modelLoad == ModelLoadState.READY
    val isBusy: Boolean
        get() = isSwitching || isDownloading || isDeleting || isRunning || batchProgress != null ||
            isInstallingVoice || voice?.busy == true
    val canSelectModel: Boolean get() = !isBusy || pendingModelId != null
    val selectedModelId: String? get() = pendingModelId ?: modelMenu.effectiveId
    val canEdit: Boolean
        get() = !isSwitching && !isDownloading && !isInstallingVoice &&
            !isPreparing && modelLoad != ModelLoadState.FAILED
    val canChat: Boolean get() = canEdit && modelLoad == ModelLoadState.READY
    val canSubmit: Boolean get() = canChat && !isBusy
    val canSend: Boolean get() = canSubmit && prompt.isNotBlank() && !isOverBudget
    val canDownload: Boolean
        get() = !isBusy && support.canDownload && support.availability == EngineAvailability.DOWNLOADABLE
    fun canDelete(modelId: String): Boolean =
        !isBusy && !isPreparing && modelMenu.choices.any { it.id == modelId && it.canDelete }

    val hasDownloadedModel: Boolean
        get() = modelMenu.effectiveModelBytes != null

    val estimatedTokens: Int
        get() = PrepareLocalInferenceUseCase.estimateTokens(prompt.trim())

    val isOverBudget: Boolean
        get() = estimatedTokens > tokenBudget
}
