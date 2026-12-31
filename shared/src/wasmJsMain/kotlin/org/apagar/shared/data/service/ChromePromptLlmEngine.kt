@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package org.apagar.shared.data.service

import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.await
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.apagar.shared.domain.model.DeviceSupport
import org.apagar.shared.domain.model.DownloadOutcome
import org.apagar.shared.domain.model.EngineAvailability
import org.apagar.shared.domain.model.InferenceUnavailableReason
import org.apagar.shared.domain.model.LocalModelChooser
import org.apagar.shared.domain.model.LocalModelMenu
import org.apagar.shared.domain.model.ModelChoice
import org.apagar.shared.domain.model.PlatformModel
import org.apagar.shared.domain.service.ChatTurn
import org.apagar.shared.domain.service.GenerationChunk
import org.apagar.shared.domain.service.TurnBasedEngine

private const val STATUS_AVAILABLE = "available"
private const val STATUS_DOWNLOADABLE = "downloadable"
private const val STATUS_DOWNLOADING = "downloading"
private const val MIN_CHROME_VERSION = 148
private const val POLL_INTERVAL_MS = 200L
private const val AVAILABILITY_TIMEOUT_MS = 90_000L

/** Poll cadence while draining streamed tokens; small enough to read as a typewriter effect. */
private const val STREAM_POLL_MS = 50L
private const val STREAM_TIMEOUT_MS = 180_000L

private fun unsupportedBrowser(): DeviceSupport = DeviceSupport(
    availability = EngineAvailability.UNAVAILABLE,
    summary = "Este navegador no ofrece la API de Gemini Nano. Requiere Chrome " +
        "$MIN_CHROME_VERSION+ de escritorio en un equipo compatible.",
    reason = InferenceUnavailableReason.DEVICE_UNSUPPORTED,
)

private fun outdatedChrome(): DeviceSupport = DeviceSupport(
    availability = EngineAvailability.UNAVAILABLE,
    summary = "Tu Chrome es anterior a la versión $MIN_CHROME_VERSION. " +
        "Actualiza Chrome de escritorio para usar Gemini Nano.",
    reason = InferenceUnavailableReason.OS_VERSION_UNSUPPORTED,
)

@Suppress("TooGenericExceptionCaught")
private suspend fun availabilitySupport(): DeviceSupport =
    try {
        val status = withTimeoutOrNull(AVAILABILITY_TIMEOUT_MS) {
            jsStringToKotlin(nanoAvailability().await())
        } ?: error("Gemini Nano availability timed out")
        val availability = toAvailability(status)
        DeviceSupport(
            availability = availability,
            summary = summaryFor(status),
            canDownload = availability == EngineAvailability.DOWNLOADABLE,
        )
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (e: Throwable) {
        Napier.w("LanguageModel.availability() falló", e)
        DeviceSupport(
            availability = EngineAvailability.UNAVAILABLE,
            summary = "La Prompt API respondió con un error. Comprueba que usas Chrome " +
                "$MIN_CHROME_VERSION+ de escritorio en un equipo compatible.",
            reason = InferenceUnavailableReason.TEMPORARY_ERROR,
        )
    }

@Suppress("TooGenericExceptionCaught")
private suspend fun CoroutineScope.downloadAndWait(onProgress: (Float?) -> Unit): DownloadOutcome =
    try {
        val session = beginModelDownload()
        val monitor = launch {
            while (true) {
                onProgress(session.progress.toFloat())
                delay(POLL_INTERVAL_MS)
            }
        }
        try {
            session.ready.await()
        } finally {
            monitor.cancel()
            session.destroy()
        }
        onProgress(1f)
        DownloadOutcome.Completed
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (e: Throwable) {
        Napier.w("Descarga del modelo local falló", e)
        DownloadOutcome.Failed(e.message ?: "Falló la descarga del modelo local")
    }

private fun summaryFor(status: String): String = when (status) {
    STATUS_AVAILABLE ->
        "Modelo Gemini Nano disponible en el navegador."
    STATUS_DOWNLOADABLE ->
        "Pulsa el botón de descarga para que Chrome descargue Gemini Nano."
    STATUS_DOWNLOADING ->
        "Chrome ya está descargando Gemini Nano. Pulsa el botón de descarga para ver el progreso."
    else ->
        "Este equipo no puede ejecutar Gemini Nano (revisa RAM, núcleos de CPU y espacio libre)."
}

private fun toAvailability(status: String): EngineAvailability = when (status) {
    STATUS_AVAILABLE -> EngineAvailability.AVAILABLE
    // A browser-wide download is not an app download. Only the user's button starts our progress UI.
    STATUS_DOWNLOADABLE, STATUS_DOWNLOADING -> EngineAvailability.DOWNLOADABLE
    else -> EngineAvailability.UNAVAILABLE
}

/**
 * Wasm/Web on-device engine backed by Chrome's Prompt API (Gemini Nano). Local-only: when the model
 * is not [EngineAvailability.AVAILABLE] a request is never made. Downloads are only triggered from
 * an explicit user gesture.
 *
 * Responses are streamed rather than awaited whole, because waiting for the complete generation
 * leaves the screen blank for seconds. The session created by [warmUp] is consumed by the next
 * request, so the model is already loaded when the user submits a prompt.
 */
class ChromePromptLlmEngine : TurnBasedEngine {

    private var operation: Job? = null
    private var warmedSession: LanguageModelSession? = null
    private var lastSupport: DeviceSupport? = null

    // Own only the child scope, never the caller's job. Stop can race the next selection.
    private suspend fun <T> runOperation(block: suspend CoroutineScope.() -> T): T = coroutineScope {
        val previous = operation
        val current = coroutineContext.job
        operation = current
        try {
            previous?.cancelAndJoin()
            block()
        } finally {
            if (operation === current) operation = null
        }
    }

    private fun browserIssue(): DeviceSupport? = when {
        !isSecureContext() -> DeviceSupport(
            availability = EngineAvailability.UNAVAILABLE,
            summary = "Gemini Nano requiere una conexión segura. Abre https://apagar.org en Chrome de escritorio " +
                "o usa localhost para probarlo en este equipo.",
            reason = InferenceUnavailableReason.DEVICE_UNSUPPORTED,
        )
        !hasLanguageModel() -> unsupportedBrowser()
        chromeMajorVersion() in 1 until MIN_CHROME_VERSION -> outdatedChrome()
        else -> null
    }

    override suspend fun support(): DeviceSupport =
        browserIssue() ?: availabilitySupport().also { support ->
            // Keep the picker retryable after a transient Chrome failure.
            lastSupport = support.takeUnless { it.reason == InferenceUnavailableReason.TEMPORARY_ERROR }
        }

    override suspend fun modelMenu(): LocalModelMenu {
        val requirements = listOf(
            "Chrome $MIN_CHROME_VERSION+ de escritorio con la API de Gemini Nano. Usa HTTPS o localhost.",
            "Windows 10 u 11, macOS 13+, Linux o Chromebook Plus (ChromeOS 16389.0.0+).",
            "CPU: 4 núcleos y 16 GB de RAM como mínimo, o GPU con más de 4 GB de memoria gráfica.",
            "22 GB libres en el disco del perfil de Chrome. Descarga inicial con conexión sin límite de datos.",
            "No necesita WebGPU. En Android usa la app nativa con AICore, no Chrome móvil.",
        )
        // Chrome's first availability check can take a minute. Listing Nano must not block Gemma.
        val known = browserIssue() ?: lastSupport
        if (known != null) return LocalModelChooser.platformMenu(known, requirements, manager = "Chrome")
        val choice = ModelChoice(
            id = PlatformModel.ID,
            displayName = PlatformModel.DISPLAY_NAME,
            subtitle = "Chrome comprobará la disponibilidad al seleccionar",
            enabled = true,
            requirements = requirements,
        )
        return LocalModelMenu(choices = listOf(choice))
    }

    override suspend fun downloadModel(onProgress: (Float?) -> Unit): DownloadOutcome =
        runOperation {
            when (support().availability) {
                // Chrome may have finished a browser-wide download since the button appeared.
                EngineAvailability.AVAILABLE -> DownloadOutcome.Completed
                EngineAvailability.DOWNLOADABLE -> downloadAndWait(onProgress)
                else -> DownloadOutcome.NotAvailable
            }
        }

    /**
     * Pre-creates a session so the model is loaded before the user submits. `LanguageModel.create()`
     * dominates the first request's latency, and it is wasted work to pay it after the click.
     */
    @Suppress("TooGenericExceptionCaught")
    override suspend fun warmUp(): Boolean = runOperation {
        if (warmedSession != null || support().availability != EngineAvailability.AVAILABLE) {
            return@runOperation warmedSession != null
        }
        warmedSession = try {
            createSession()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Throwable) {
            Napier.w("No se pudo precalentar la sesión local", e)
            null
        }
        warmedSession != null
    }

    @Suppress("TooGenericExceptionCaught")
    override fun generateTurn(turn: ChatTurn): Flow<GenerationChunk> = flow {
        runOperation {
            if (support().availability != EngineAvailability.AVAILABLE) return@runOperation
            val session = try {
                takeSession(turn)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                emit(GenerationChunk.Failure("No se pudo iniciar la sesión de Gemini Nano."))
                return@runOperation
            }
            try {
                emitStream(session, turn.currentPrompt)
            } finally {
                session.destroy()
            }
        }
    }

    override suspend fun releaseForSwitch() {
        val active = operation
        close()
        active?.join()
    }

    override fun close() {
        operation?.cancel()
        warmedSession?.destroy()
        warmedSession = null
    }

    private suspend fun takeSession(turn: ChatTurn): LanguageModelSession {
        val warmed = warmedSession
        warmedSession = null
        // Chrome accepts initialPrompts only at creation. Never replay a transcript as one user prompt.
        if (turn.history.isEmpty()) return warmed ?: createSession()
        warmed?.destroy()
        return createSession(turn.history)
    }
}

/** Emits cumulative snapshots until the stream closes, so partial text renders immediately. */
private suspend fun FlowCollector<GenerationChunk>.emitStream(session: LanguageModelSession, prompt: String) {
    val accumulator = StreamingTextAccumulator()
    session.start(prompt)
    withTimeoutOrNull(STREAM_TIMEOUT_MS) {
        while (!session.done) {
            delay(STREAM_POLL_MS)
            emitPendingChunks(session, accumulator)
        }
    }
    emitPendingChunks(session, accumulator)
    // A partial reply from a failed stream must not become the next turn's history.
    when {
        !session.done -> emit(GenerationChunk.Failure("Gemini Nano tardó demasiado. Vuelve a intentarlo."))
        session.failed -> emit(GenerationChunk.Failure("Gemini Nano no pudo completar la respuesta."))
        accumulator.text().isEmpty() -> emit(GenerationChunk.Text(""))
    }
}

private suspend fun FlowCollector<GenerationChunk>.emitPendingChunks(
    session: LanguageModelSession,
    accumulator: StreamingTextAccumulator,
) {
    var chunk = session.shift()
    while (chunk.isNotEmpty()) {
        emit(GenerationChunk.Text(accumulator.append(chunk)))
        chunk = session.shift()
    }
}
