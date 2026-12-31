package org.apagar.shared.presentation

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.seconds

enum class SetupStage { CHECK, DOWNLOAD, INITIALIZE, VOICE }

private const val DIM_ALPHA = 0.25f

/** A liveness cue, not a percentage: LiteRT does not report initialization progress. */
val initializationPulse = flow {
    var bright = true
    while (true) {
        emit(if (bright) 1f else DIM_ALPHA)
        delay(1.seconds)
        bright = !bright
    }
}

data class ModelSetupProgress(
    val name: String,
    val stage: SetupStage,
    val percent: Int?,
    val includeVoice: Boolean,
) {
    val label: String get() = when (stage) {
        SetupStage.CHECK -> "Comprobando disponibilidad…"
        SetupStage.DOWNLOAD -> "Descargando modelo…"
        SetupStage.INITIALIZE -> "Cargando en memoria…"
        SetupStage.VOICE -> "Modelo listo"
    }
    val voiceLabel: String get() = if (stage == SetupStage.VOICE) "Instalando TinyASR…" else "TinyASR · En espera"
}

private const val FULL_PERCENT = 100

val LocalInferenceUiState.setupProgress: ModelSetupProgress?
    get() {
        if (isSwitching && pendingModelId != null) {
            val name = modelMenu.choices.firstOrNull { it.id == pendingModelId }?.displayName
            return ModelSetupProgress(name ?: "Modelo local", SetupStage.CHECK, null, includeVoice = false)
        }
        val stage = when {
            isPreparing -> SetupStage.INITIALIZE
            isDownloading && !hasDownloadedModel -> SetupStage.DOWNLOAD
            isInstallingVoice -> SetupStage.VOICE
            else -> return null
        }
        val percent = when (stage) {
            SetupStage.DOWNLOAD -> downloadProgress?.let { (it.coerceIn(0f, 1f) * FULL_PERCENT).roundToInt() }
            SetupStage.CHECK, SetupStage.INITIALIZE -> null
            SetupStage.VOICE -> voice?.progress ?: 0
        }
        return ModelSetupProgress(activeModelName ?: "Modelo local", stage, percent, includeVoice)
    }

/** Optional bridge for a separate native window. Never retains a platform view or a chat transcript. */
class ModelSetupHost {
    class Window internal constructor(initial: ModelSetupProgress, val cancelVoice: () -> Unit) {
        internal val updates = MutableStateFlow(initial)
        val progress = updates.asStateFlow()
        private val drawn = CompletableDeferred<Unit>()
        private val stopped = CompletableDeferred<Unit>()

        fun initializationDrawn() = drawn.complete(Unit)
        fun chatStopped() = stopped.complete(Unit)

        internal suspend fun awaitScreen() {
            drawn.await()
            stopped.await()
        }
    }

    private val current = MutableStateFlow<Window?>(null)
    val active = current.asStateFlow()

    internal fun observe(scope: CoroutineScope, state: StateFlow<LocalInferenceUiState>, cancelVoice: () -> Unit) {
        scope.launch {
            var window: Window? = null
            try {
                state.map { it.setupProgress }.distinctUntilChanged().collect { progress ->
                    if (progress == null) {
                        current.compareAndSet(window, null)
                        window = null
                    } else {
                        val session = window ?: Window(progress, cancelVoice).also { window = it }
                        session.updates.value = progress
                        current.value = session
                    }
                }
            } finally {
                current.compareAndSet(window, null)
            }
        }
    }
}
