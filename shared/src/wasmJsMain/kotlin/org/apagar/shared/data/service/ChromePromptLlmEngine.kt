@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package org.apagar.shared.data.service

import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.await
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow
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
import kotlin.js.ExperimentalWasmJsInterop
import kotlin.js.JsAny
import kotlin.js.JsString
import kotlin.js.Promise
import kotlin.js.js

private const val STATUS_AVAILABLE = "available"
private const val STATUS_DOWNLOADABLE = "downloadable"
private const val STATUS_DOWNLOADING = "downloading"
private const val MIN_CHROME_VERSION = 148
private const val POLL_INTERVAL_MS = 200L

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
        val status = jsStringToKotlin(nanoAvailability().await())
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
        val monitor = launch {
            while (true) {
                onProgress(currentDownloadProgress().toFloat())
                delay(POLL_INTERVAL_MS)
            }
        }
        try {
            beginModelDownload().await()
        } finally {
            monitor.cancel()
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

    private var warmedSession: LanguageModelSession? = null
    private var lastSupport: DeviceSupport? = null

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
        browserIssue() ?: availabilitySupport().also { lastSupport = it }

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
        coroutineScope {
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
    override suspend fun warmUp(): Boolean {
        if (warmedSession != null || support().availability != EngineAvailability.AVAILABLE) {
            return warmedSession != null
        }
        warmedSession = try {
            createSession()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Throwable) {
            Napier.w("No se pudo precalentar la sesión local", e)
            null
        }
        return warmedSession != null
    }

    @Suppress("TooGenericExceptionCaught")
    override fun generateTurn(turn: ChatTurn): Flow<GenerationChunk> = flow {
        if (support().availability != EngineAvailability.AVAILABLE) {
            return@flow
        }
        val session = try {
            takeSession(turn)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            emit(GenerationChunk.Failure("No se pudo iniciar la sesión de Gemini Nano."))
            return@flow
        }
        try {
            emitStream(session, turn.currentPrompt)
        } finally {
            clearStreamState()
            session.destroy()
        }
    }

    /** Destroys the unused pre-warmed session so it does not outlive the screen. */
    override fun close() {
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

    /** Emits cumulative snapshots until the stream closes, so partial text renders immediately. */
    private suspend fun FlowCollector<GenerationChunk>.emitStream(session: LanguageModelSession, prompt: String) {
        val accumulator = StreamingTextAccumulator()
        startStreamPump(session, prompt)
        withTimeoutOrNull(STREAM_TIMEOUT_MS) {
            while (!isStreamDone()) {
                delay(STREAM_POLL_MS)
                emitPendingChunks(accumulator)
            }
        }
        emitPendingChunks(accumulator)
        // A partial reply from a failed stream must not become the next turn's history.
        when {
            !isStreamDone() -> emit(GenerationChunk.Failure("Gemini Nano tardó demasiado. Vuelve a intentarlo."))
            streamFailed() -> emit(GenerationChunk.Failure("Gemini Nano no pudo completar la respuesta."))
            accumulator.text().isEmpty() -> emit(GenerationChunk.Text(""))
        }
    }

    private suspend fun FlowCollector<GenerationChunk>.emitPendingChunks(
        accumulator: StreamingTextAccumulator,
    ) {
        var chunk = shiftStreamChunk()
        while (chunk.isNotEmpty()) {
            emit(GenerationChunk.Text(accumulator.append(chunk)))
            chunk = shiftStreamChunk()
        }
    }

}
