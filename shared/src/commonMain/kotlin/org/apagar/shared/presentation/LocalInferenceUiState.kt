package org.apagar.shared.presentation

import org.apagar.shared.domain.model.DeviceSupport
import org.apagar.shared.domain.model.EngineAvailability
import org.apagar.shared.domain.model.InferenceMetrics
import org.apagar.shared.domain.model.LocalModelOption
import org.apagar.shared.domain.usecase.PrepareLocalInferenceUseCase

/** Sender role for a message in the on-device chat feed. */
enum class ChatRole {
    USER,
    ASSISTANT,
}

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
 *
 * [liveMetrics] holds the throughput of the generation in flight, so the UI can show tokens per
 * second while the model is still writing.
 */
data class LocalInferenceUiState(
    val support: DeviceSupport = DeviceSupport(
        availability = EngineAvailability.UNAVAILABLE,
        summary = "Comprobando disponibilidad del modelo local…",
    ),
    val prompt: String = "",
    val messages: List<ChatMessage> = emptyList(),
    val isRunning: Boolean = false,
    val isDownloading: Boolean = false,
    val downloadProgress: Float? = null,
    val notice: String? = null,
    val tokenBudget: Int = PrepareLocalInferenceUseCase.DEFAULT_TOKEN_BUDGET,
    /** Throughput of the in-flight generation, or null when nothing is running. */
    val liveMetrics: InferenceMetrics? = null,
    /** Name of the model that is answering, shown in the chat bubbles. */
    val activeModelName: String? = null,
    /** The models the user can choose from, best first. */
    val availableModels: List<LocalModelOption> = emptyList(),
    /** Id of the chosen model, or null when the device decides. */
    val selectedModelId: String? = null,
) {
    val estimatedTokens: Int
        get() = PrepareLocalInferenceUseCase.estimateTokens(prompt.trim())

    val isOverBudget: Boolean
        get() = estimatedTokens > tokenBudget
}
