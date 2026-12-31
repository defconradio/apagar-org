package org.apagar.shared.presentation

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.apagar.shared.domain.service.Dictation
import org.apagar.shared.domain.service.SpeechRecognitionEngine
import org.apagar.shared.domain.service.VoiceFile
import org.apagar.shared.domain.service.VoiceLanguage

sealed interface VoiceAction {
    data object DOWNLOAD : VoiceAction
    data object DOWNLOAD_FROM_MIC : VoiceAction
    data object DELETE : VoiceAction
    data object RECORD : VoiceAction
    data object SEND : VoiceAction
    data object CANCEL : VoiceAction
    data object DENIED : VoiceAction
    data class Transcribe(val file: VoiceFile) : VoiceAction
}

enum class VoicePhase { IDLE, DOWNLOADING, DELETING, STARTING, LISTENING, FINISHING, TRANSCRIBING }

data class VoiceState(
    val ready: Boolean = false,
    val language: VoiceLanguage = VoiceLanguage.AUTO,
    val phase: VoicePhase = VoicePhase.IDLE,
    val progress: Int = 0,
    val fromMic: Boolean = false,
    val preview: Dictation = Dictation(),
) {
    val busy get() = phase != VoicePhase.IDLE
    val transcribing get() = phase == VoicePhase.TRANSCRIBING
    val recording get() = transcribing || phase == VoicePhase.STARTING ||
        phase == VoicePhase.LISTENING || phase == VoicePhase.FINISHING
}

internal class ChatVoice(
    private val scope: CoroutineScope,
    private val engine: SpeechRecognitionEngine,
    private val state: MutableStateFlow<LocalInferenceUiState>,
    private val sendPrompt: () -> Unit,
) {
    private var job: Job? = null

    init {
        loadVoiceState()
    }

    // A named scope avoids a Kotlin initializer lambda colliding with D8's ChatVoice$1.
    private fun loadVoiceState() {
        scope.launch {
            val installed = runCatching { engine.ready() }.getOrDefault(false)
            ensureActive()
            state.update { it.copy(voice = VoiceState(installed, engine.language)) }
        }
    }

    fun select(language: VoiceLanguage) {
        val voice = state.value.voice ?: return
        if (voice.busy) return
        engine.language = language
        state.update { it.copy(voice = voice.copy(language = language)) }
    }

    fun act(action: VoiceAction) {
        val current = state.value
        val voice = current.voice ?: return
        val blockedFile = action is VoiceAction.Transcribe && (!voice.ready || !current.canEdit)
        if (blockedFile || (current.isPreparing && action != VoiceAction.CANCEL)) return
        when (action) {
            VoiceAction.CANCEL -> job?.cancel()
            VoiceAction.DENIED -> state.update { it.copy(notice = "Permite el acceso al micrófono para dictar.") }
            VoiceAction.SEND -> if (voice.phase == VoicePhase.LISTENING) {
                state.update { it.copy(voice = voice.copy(phase = VoicePhase.FINISHING)) }
                engine.finish()
            }
            else -> if (!current.isBusy && job?.isActive != true) {
                job = scope.launch { execute(action, voice) }
            }
        }
    }

    /** Cancelling the optional voice step must not cancel the already loaded chat model. */
    suspend fun installForModel() {
        val voice = state.value.voice ?: return
        if (voice.ready || voice.busy) return
        coroutineScope {
            job = launch { execute(VoiceAction.DOWNLOAD, voice) }
        }
    }

    private suspend fun execute(action: VoiceAction, voice: VoiceState) {
        val phase = when (action) {
            VoiceAction.DOWNLOAD, VoiceAction.DOWNLOAD_FROM_MIC -> VoicePhase.DOWNLOADING
            VoiceAction.DELETE -> VoicePhase.DELETING
            is VoiceAction.Transcribe -> VoicePhase.TRANSCRIBING
            else -> VoicePhase.STARTING
        }
        state.update {
            it.copy(voice = voice.copy(phase = phase, fromMic = action == VoiceAction.DOWNLOAD_FROM_MIC), notice = null)
        }
        var installed = voice.ready
        var submit = false
        try {
            when (action) {
                VoiceAction.DOWNLOAD, VoiceAction.DOWNLOAD_FROM_MIC -> {
                    engine.download { percent ->
                        state.update { it.copy(voice = it.voice?.copy(progress = percent)) }
                    }
                    installed = true
                }
                VoiceAction.DELETE -> {
                    engine.delete()
                    installed = false
                }
                is VoiceAction.Transcribe -> {
                    val result = engine.transcribe(action.file) { preview ->
                        state.update { it.copy(voice = it.voice?.copy(preview = preview)) }
                    }
                    currentCoroutineContext().ensureActive()
                    appendTranscript(result)
                }
                VoiceAction.RECORD -> submit = dictate()
                else -> error("Unexpected voice action")
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            installed = runCatching { engine.ready() }.getOrDefault(false)
            val message = failureMessage(action, installed)
            state.update { it.copy(notice = message) }
        } finally {
            val idle = voice.copy(ready = installed, language = engine.language)
            state.update { it.copy(voice = idle) }
        }
        // Release the recording busy state before entering the normal send path.
        if (submit && state.value.canSend) sendPrompt()
    }

    private fun failureMessage(action: VoiceAction, installed: Boolean): String = when {
        installed && action is VoiceAction.Transcribe ->
            "No se pudo leer el audio. Prueba otro archivo de audio o un vídeo con sonido."
        installed && action == VoiceAction.RECORD -> "No se pudo dictar. Comprueba el micrófono y sus permisos."
        else -> "No se pudo preparar TinyASR. Comprueba la conexión y el espacio disponible."
    }

    private suspend fun dictate(): Boolean {
        val result = engine.record { preview ->
            state.update {
                val phase = if (it.voice?.phase == VoicePhase.FINISHING) VoicePhase.FINISHING else VoicePhase.LISTENING
                it.copy(voice = it.voice?.copy(phase = phase, preview = preview))
            }
        }
        // Only a successful microphone dictation may change the remembered language.
        if (result.text.isNotBlank() && engine.language == VoiceLanguage.AUTO) {
            VoiceLanguage.entries.firstOrNull { it.code == result.language }?.let { engine.language = it }
        }
        appendTranscript(result)
        return result.text.isNotBlank() && state.value.voice?.phase == VoicePhase.FINISHING
    }

    private fun appendTranscript(result: Dictation) {
        state.update {
            if (result.text.isBlank()) it.copy(notice = "No se detectó voz. Inténtalo de nuevo.")
            else it.copy(prompt = listOf(it.prompt.trimEnd(), result.text).filter(String::isNotEmpty).joinToString(" "))
        }
    }
}
