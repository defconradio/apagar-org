package org.apagar.shared.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.apagar.shared.domain.model.BackendPreference
import org.apagar.shared.domain.model.EngineAvailability
import org.apagar.shared.domain.model.InferenceMetrics
import org.apagar.shared.domain.model.LlmGenerationResult
import org.apagar.shared.domain.model.LocalGenerationEvent
import org.apagar.shared.domain.service.SpeechRecognitionEngine
import org.apagar.shared.domain.service.VoiceLanguage
import org.apagar.shared.domain.usecase.PrepareLocalInferenceUseCase

/**
 * MVVM state holder for on-device inference. Exposes an immutable [StateFlow] and consumes intent
 * events; it never reaches the network for inference because the underlying engine is local-only.
 *
 * The ViewModel loads the selected model, streams partial text into the active
 * assistant message bubble, and supports cancelling or clearing the conversation.
 */
class LocalInferenceViewModel(
    private val prepareLocalInference: PrepareLocalInferenceUseCase,
    speech: SpeechRecognitionEngine? = null,
    private val setupHost: ModelSetupHost? = null,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        LocalInferenceUiState(
            globalPrompt = prepareLocalInference.globalPrompt,
            historyLimit = prepareLocalInference.conversationContext?.limit,
            tokenBudget = prepareLocalInference.questionBudget,
        ),
    )
    val uiState: StateFlow<LocalInferenceUiState> = _uiState.asStateFlow()
    private val voice = speech?.let { ChatVoice(viewModelScope, it, _uiState) { sendPrompt() } }

    val voiceAction: (VoiceAction) -> Unit = { voice?.act(it) }
    val selectVoiceLanguage: (VoiceLanguage) -> Unit = { voice?.select(it) }
    val updatePrompt: (String) -> Unit = { value ->
        _uiState.update { if (it.canEdit) it.copy(prompt = value) else it }
    }
    val dismissNotice: () -> Unit = { _uiState.update { it.copy(notice = null) } }

    private var generationJob: Job? = null
    private var preparationJob: Job? = null
    private val preparationLock = Mutex()
    private var nextMessageId: Long = 1L

    /** The catalogue of on-device models and the one the user picked. */
    private val modelChoice = LocalModelChoice(prepareLocalInference)

    val chatDownloads = prepareLocalInference.modelDownloads?.let { downloads ->
        ChatDownloads(viewModelScope, _uiState, downloads, prepareLocalInference::deleteModel) {
            val menu = modelChoice.menu()
            val previous = _uiState.value.modelMenu
            if (previous.effectiveModelBytes != menu.effectiveModelBytes ||
                previous.effective?.backends?.active != menu.effective?.backends?.active
            ) {
                refreshSupport()
            } else {
                _uiState.update { it.copy(modelMenu = menu) }
            }
        }
    }

    /** Drives the download and the removal of the on-device model file. */
    private val modelFiles = LocalModelFiles(
        scope = viewModelScope,
        useCase = prepareLocalInference,
        onStateChange = { action, progress ->
            _uiState.update {
                it.copy(
                    isDownloading = action == ModelFileAction.DOWNLOAD,
                    isDeleting = action is ModelFileAction.Delete,
                    downloadProgress = progress,
                )
            }
        },
        onNotice = { message ->
            _uiState.update { it.copy(notice = message, includeVoice = it.includeVoice && message == null) }
        },
        onCompleted = { action ->
            val state = _uiState.value
            if (action is ModelFileAction.Delete && !action.targetsActiveModel(state)) {
                val menu = modelChoice.menu()
                _uiState.update { it.copy(modelMenu = menu) }
            } else {
                if (action == ModelFileAction.DOWNLOAD) _uiState.update { it.copy(modelLoad = ModelLoadState.LOADING) }
                refreshSupport()
            }
        },
    )

    init {
        setupHost?.observe(viewModelScope, uiState) { voiceAction(VoiceAction.CANCEL) }
        refreshSupport(openingChat = true)
    }

    fun refreshSupport(openingChat: Boolean = false, modelId: String? = null) {
        preparationJob?.cancel()
        preparationJob = viewModelScope.launch {
            // A newer selection can replace a queued one, but cannot bypass the old runtime's cleanup.
            preparationLock.withLock {
                if (openingChat) modelChoice.selectGemma3OnOpen()
                if (modelId != null) {
                    val accepted = modelChoice.select(modelId)
                    ensureActive()
                    _uiState.update {
                        if (accepted) it.copy(messages = emptyList())
                        else it.copy(isSwitching = false, pendingModelId = null, notice = MODEL_NOT_AVAILABLE)
                    }
                    if (!accepted && !_uiState.value.isPreparing) return@withLock
                }
                val support = prepareLocalInference.support()
                val menu = modelChoice.menu()
                val load = support.availability == EngineAvailability.AVAILABLE
                ensureActive()
                _uiState.update {
                    it.copy(
                        support = support,
                        modelMenu = menu,
                        activeModelName = menu.effectiveName,
                        isSwitching = false,
                        pendingModelId = null,
                        modelLoad = if (load) ModelLoadState.LOADING else ModelLoadState.IDLE,
                        includeVoice = load && it.includeVoice,
                    )
                }
                if (!load) return@withLock
                setupHost?.active?.filterNotNull()?.first()?.awaitScreen()
                val loaded = prepareLocalInference.warmUp()
                ensureActive()
                _uiState.update {
                    it.copy(modelLoad = if (loaded) ModelLoadState.READY else ModelLoadState.FAILED)
                }
                if (loaded && _uiState.value.includeVoice) {
                    voice?.installForModel()
                    _uiState.update { it.copy(includeVoice = false) }
                }
            }
        }
    }

    /**
     * Switches the on-device model to [modelId].
     *
     * The change is applied immediately, but it does not fetch anything: the user still has to
     * download the newly chosen model, and the previously downloaded one stays on disk until it is
     * deleted.
     */
    fun selectModel(modelId: String) {
        val current = _uiState.value
        if (!current.canSelectModel || modelId == current.selectedModelId) return
        _uiState.update {
            it.copy(isSwitching = true, pendingModelId = modelId, notice = null, includeVoice = false)
        }
        refreshSupport(modelId = modelId)
    }

    /** Pick a runtime before loading a new model. Switching only the runtime keeps the chat. */
    fun selectBackend(modelId: String, preference: BackendPreference) {
        val state = _uiState.value
        if (state.isBusy || state.isPreparing) return
        val changed = modelChoice.selectBackend(state.modelMenu, modelId, preference) ?: return
        if (modelId != state.selectedModelId) {
            selectModel(modelId)
        } else if (!changed) {
            modelChoice.refreshBackendMenu(viewModelScope, _uiState)
        } else {
            _uiState.update { it.copy(isSwitching = true, notice = null, includeVoice = false) }
            refreshSupport()
        }
    }

    /** Thinking applies to the next request without reloading the model or resetting the chat. */
    fun setThinking(enabled: Boolean) {
        val state = _uiState.value
        val modelId = state.modelMenu.effectiveId ?: return
        val current = state.modelMenu.thinking
        val unchanged = current == null || current == enabled
        if (state.isBusy || state.isPreparing || unchanged) return
        if (prepareLocalInference.thinkingControl?.setThinking(modelId, enabled) == true) {
            _uiState.update { it.copy(modelMenu = it.modelMenu.copy(thinking = enabled)) }
        }
    }

    fun saveSettings(prompt: String, count: Int?, language: VoiceLanguage? = null, historyLimit: Int? = null) {
        if (language != null) selectVoiceLanguage(language)
        if (prompt.trim() != _uiState.value.globalPrompt) {
            val saved = prepareLocalInference.saveGlobalPrompt(prompt)
            _uiState.update {
                it.copy(
                    globalPrompt = prepareLocalInference.globalPrompt,
                    tokenBudget = prepareLocalInference.questionBudget,
                    notice = if (saved) it.notice else "No se pudo guardar el prompt fuera de esta sesión.",
                )
            }
        }
        val context = prepareLocalInference.conversationContext
        if (historyLimit != null && context != null && historyLimit != context.limit) {
            val saved = context.saveLimit(historyLimit)
            _uiState.update {
                it.copy(
                    historyLimit = context.limit,
                    notice = if (saved) it.notice else "El ajuste de contexto solo se aplicará en esta sesión.",
                )
            }
        }
        val state = _uiState.value
        val settings = state.modelMenu.cpuSettings?.takeUnless { state.isBusy } ?: return
        if (count == null || !settings.supports(count) || settings.requested == count) return
        _uiState.update { it.copy(isSwitching = true) }
        viewModelScope.launch {
            preparationJob?.cancelAndJoin()
            prepareLocalInference.cpuControl?.configure(settings.copy(requested = count))
            refreshSupport()
        }
    }

    /** Sends the current composer text or the selected starter. */
    fun sendPrompt(rawPrompt: String = _uiState.value.prompt) {
        val current = _uiState.value
        val trimmed = rawPrompt.trim()
        if (trimmed.isEmpty() || !current.canSubmit) return

        val userMsgId = nextMessageId++
        val assistantMsgId = nextMessageId++
        generationJob?.cancel()
        generationJob = viewModelScope.launch {
            _uiState.update { state ->
                state.copy(
                    prompt = "",
                    isRunning = true,
                    notice = null,
                    messages = state.messages + listOf(
                        ChatMessage(
                            id = userMsgId,
                            role = ChatRole.USER,
                            text = trimmed,
                            modelName = state.activeModelName,
                        ),
                        ChatMessage(
                            id = assistantMsgId,
                            role = ChatRole.ASSISTANT,
                            text = "",
                            isStreaming = true,
                            modelName = state.activeModelName,
                        ),
                    ),
                )
            }
            prepareLocalInference(trimmed).collect { event ->
                when (event) {
                    is LocalGenerationEvent.Partial -> _uiState.update { it.streamingReply(assistantMsgId, event) }
                    is LocalGenerationEvent.Done -> {
                        applyResult(
                            state = _uiState,
                            result = event.result,
                            assistantMsgId = assistantMsgId,
                            submittedPrompt = trimmed,
                        )
                        if (event.result is LlmGenerationResult.Failed) refreshSupport()
                        if (event.result is LlmGenerationResult.Success) {
                            modelChoice.refreshBackendMenu(viewModelScope, _uiState)
                        }
                    }
                }
            }
        }
    }

    fun stop() {
        generationJob?.cancel()
        generationJob = null
        _uiState.update { state ->
            state.copy(
                isRunning = false,
                messages = state.messages.mapNotNull { msg ->
                    when {
                        !msg.isStreaming -> msg
                        msg.text.isBlank() -> null
                        else -> msg.copy(isStreaming = false)
                    }
                },
            )
        }
    }

    fun clearConversation() {
        generationJob?.cancel()
        generationJob = null
        prepareLocalInference.resetConversation()
        _uiState.update {
            it.copy(messages = emptyList(), isRunning = false, notice = null)
        }
    }

    /**
     * Downloads or removes the on-device model file.
     *
     * Both are long-running operations on a multi-gigabyte file, so they share one entry point and
     * share the busy state that stops a second operation from starting on top of the first.
     */
    fun manageModelFile(action: ModelFileAction, includeVoice: Boolean = false) {
        val state = _uiState.value
        val unavailable = when (action) {
            ModelFileAction.DOWNLOAD -> {
                if (!state.canDownload) return
                _uiState.update { it.copy(includeVoice = includeVoice && it.voice?.ready == false) }
                DOWNLOAD_UNAVAILABLE
            }
            is ModelFileAction.Delete -> {
                if (!state.canDelete(action.modelId)) return
                NOTHING_TO_DELETE
            }
        }
        dismissNotice()
        modelFiles.run(action, unavailable)
    }

    override fun onCleared() {
        prepareLocalInference.close()
        super.onCleared()
    }

    private companion object {
        /** Shown when the model cannot be downloaded on this device. */
        const val DOWNLOAD_UNAVAILABLE = "La descarga del modelo local no está disponible aquí."

        /** Shown when there is no model on the device to remove. */
        const val NOTHING_TO_DELETE = "No hay ningún modelo local que eliminar."

        /** Shown when the user picks a model this device cannot run. */
        const val MODEL_NOT_AVAILABLE = "Ese modelo no está disponible en este dispositivo."
    }

}

/**
 * Folds the terminal result of a generation into the UI state.
 */
private fun applyResult(
    state: MutableStateFlow<LocalInferenceUiState>,
    result: LlmGenerationResult,
    assistantMsgId: Long,
    submittedPrompt: String,
) {
    state.update { current ->
        when (result) {
            is LlmGenerationResult.Success -> current.copy(
                isRunning = false,
                notice = null,
                messages = replaceMessage(
                    messages = current.messages,
                    id = assistantMsgId,
                    text = result.text,
                    isStreaming = false,
                    metrics = result.metrics,
                ),
            )

            LlmGenerationResult.ModelUnavailable -> failedTurnState(
                state = current,
                assistantMsgId = assistantMsgId,
                notice = current.support.summary,
            )

            is LlmGenerationResult.PromptTooLong -> failedTurnState(
                state = current,
                assistantMsgId = assistantMsgId,
                notice = "El texto es demasiado largo para el modelo local " +
                    "(${result.estimatedTokens} tokens estimados, máximo ${result.budget}). " +
                    "Reduce tu problema y vuelve a intentar.",
                restorePrompt = submittedPrompt.takeIf { current.prompt.isBlank() },
            )

            is LlmGenerationResult.Failed -> failedTurnState(
                state = current,
                assistantMsgId = assistantMsgId,
                notice = result.message,
                restorePrompt = submittedPrompt.takeIf { current.prompt.isBlank() },
            )
        }
    }
}

private fun LocalInferenceUiState.streamingReply(id: Long, event: LocalGenerationEvent.Partial) =
    copy(messages = replaceMessage(messages, id, event.text, isStreaming = true, metrics = event.metrics))

private fun failedTurnState(
    state: LocalInferenceUiState,
    assistantMsgId: Long,
    notice: String,
    restorePrompt: String? = null,
): LocalInferenceUiState = state.copy(
    isRunning = false,
    notice = notice,
    prompt = restorePrompt ?: state.prompt,
    messages = state.messages
        .filterNot { it.id == assistantMsgId && it.text.isBlank() }
        .map { if (it.id == assistantMsgId) it.copy(isStreaming = false) else it },
)

private fun replaceMessage(
    messages: List<ChatMessage>,
    id: Long,
    text: String,
    isStreaming: Boolean,
    metrics: InferenceMetrics? = null,
): List<ChatMessage> = messages.map { msg ->
    if (msg.id == id) msg.copy(text = text, isStreaming = isStreaming, metrics = metrics) else msg
}
