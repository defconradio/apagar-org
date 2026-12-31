package org.apagar.shared.data.service

import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.prompt.Content
import com.google.mlkit.genai.prompt.GenerateContentRequest
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import com.google.mlkit.genai.prompt.content
import io.github.aakira.napier.Napier
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flow
import org.apagar.shared.domain.model.DeviceSupport
import org.apagar.shared.domain.model.DownloadOutcome
import org.apagar.shared.domain.model.EngineAvailability
import org.apagar.shared.domain.model.InferenceUnavailableExplainer
import org.apagar.shared.domain.model.InferenceUnavailableReason
import org.apagar.shared.domain.model.LlmGenerationResult
import org.apagar.shared.domain.model.LocalModelChooser
import org.apagar.shared.domain.model.LocalModelMenu
import org.apagar.shared.domain.service.ChatTurn
import org.apagar.shared.domain.service.GenerationChunk
import org.apagar.shared.domain.service.TurnBasedEngine

internal fun ChatTurn.toMlKitRequest(): GenerateContentRequest {
    val messages = buildList {
        for (exchange in history) {
            add(content(Content.Role.USER) { text(exchange.question) })
            add(content(Content.Role.MODEL) { text(exchange.answer) })
        }
        add(content(Content.Role.USER) { text(currentPrompt) })
    }
    return GenerateContentRequest.Builder(messages).build()
}

/**
 * Android on-device engine backed by ML Kit's GenAI Prompt API (`com.google.mlkit:genai-prompt`),
 * which runs Gemini Nano through the AICore system service. No network access for inference: when
 * AICore reports the model as anything other than available, [generate] returns
 * [LlmGenerationResult.ModelUnavailable].
 *
 * The AICore client is created lazily so that constructing the engine (e.g. during Koin startup on a
 * device or emulator without AICore) never throws.
 *
 * The ML Kit GenAI API Additional Terms of Service apply. Requires `minSdk 26`.
 */
class MlKitLlmEngine : TurnBasedEngine {

    private var client: GenerativeModel? = null
    private val model: GenerativeModel get() = client ?: Generation.getClient().also { client = it }

    override suspend fun support(): DeviceSupport {
        val availability = try {
            availabilityOf(model.checkStatus())
        } catch (e: GenAiException) {
            // ML Kit reports a missing or outdated AICore as AICORE_INCOMPATIBLE; mapping the code
            // keeps the "install AICore" case distinct from an unsupported device.
            Napier.w("No se pudo consultar AICore", e)
            val reason = reasonFor(e)
            return DeviceSupport(
                availability = EngineAvailability.UNAVAILABLE,
                summary = InferenceUnavailableExplainer.explain(reason),
                reason = reason,
            )
        }
        return DeviceSupport(
            availability = availability,
            summary = summaryFor(availability),
            canDownload = availability == EngineAvailability.DOWNLOADABLE,
        )
    }

    /**
     * Gemini Nano is the only model this engine serves, and the app cannot swap it: the model lives
     * in the AICore system service, not in a file the app owns. It is still reported so the chooser
     * can show it — disabled, with the platform's own explanation, on hardware without AICore.
     */
    override suspend fun modelMenu(): LocalModelMenu = LocalModelChooser.platformMenu(
        support(),
        listOf(
            "Android 8.0+ y un dispositivo compatible con la API de Gemini Nano de ML Kit.",
            "Ejemplos: Google Pixel 9, Pixel 9 Pro, Pixel 10 y Xiaomi 15. La lista no es exhaustiva.",
            "Actualiza Android y AICore. El gestor de arranque debe estar bloqueado.",
            "La versión de Android y la RAM no bastan: AICore confirma si el modelo está disponible.",
        ),
        manager = "Android",
    )

    override suspend fun downloadModel(onProgress: (Float?) -> Unit): DownloadOutcome {
        if (support().availability != EngineAvailability.DOWNLOADABLE) {
            return DownloadOutcome.NotAvailable
        }
        return try {
            var totalBytes = 0L
            model.download().collect { status ->
                when (status) {
                    is DownloadStatus.DownloadStarted -> {
                        totalBytes = status.bytesToDownload
                        onProgress(0f)
                    }
                    is DownloadStatus.DownloadProgress -> {
                        val fraction = if (totalBytes > 0L) {
                            status.totalBytesDownloaded.toFloat() / totalBytes.toFloat()
                        } else {
                            null
                        }
                        onProgress(fraction)
                    }
                    is DownloadStatus.DownloadFailed -> throw status.e
                    else -> Unit
                }
            }
            onProgress(1f)
            DownloadOutcome.Completed
        } catch (e: GenAiException) {
            Napier.w("Descarga del modelo local falló", e)
            DownloadOutcome.Failed(e.message ?: "Falló la descarga del modelo local")
        }
    }

    override suspend fun warmUp(): Boolean = try {
        model.warmup()
        true
    } catch (e: GenAiException) {
        Napier.w("warmup de AICore falló", e)
        false
    }

    /**
     * Streams the response and additionally reports ML Kit's own token accounting, taken from
     * `UsageMetadata`. Those counts are authoritative, so the tokens-per-second figure shown to the
     * user is measured rather than estimated.
     */
    override fun generateTurn(turn: ChatTurn): Flow<GenerationChunk> =
        flow {
            if (support().availability != EngineAvailability.AVAILABLE) {
                return@flow
            }
            val accumulator = StreamingTextAccumulator()
            var outputTokens: Int? = null
            var promptTokens: Int? = null
            try {
                model.generateContentStream(turn.toMlKitRequest()).collect { response ->
                    val chunk = response.candidates.firstOrNull()?.text
                    val accumulated = accumulator.append(chunk.orEmpty())
                    if (accumulated.isNotEmpty()) emit(GenerationChunk.Text(accumulated))
                    // ML Kit reports usage on the final chunk of the stream. A count of zero means
                    // "not reported", so it is left unset and the caller falls back to its estimate.
                    response.usageMetadata?.let { usage ->
                        outputTokens = usage.candidatesTokenCount.takeIf { it > 0 }
                        promptTokens = usage.promptTokenCount.takeIf { it > 0 }
                    }
                }
            } catch (e: GenAiException) {
                // A partial stream must not be remembered as a completed answer.
                emit(GenerationChunk.Failure(InferenceUnavailableExplainer.explain(reasonFor(e))))
                return@flow
            }
            if (accumulator.text().isEmpty()) emit(GenerationChunk.Text(""))
            emit(GenerationChunk.Usage(outputTokens = outputTokens, promptTokens = promptTokens))
        }

    /** Switching back to Nano must acquire a fresh client, not reuse a closed one. */
    override fun close() {
        client?.close()
        client = null
    }

    private fun availabilityOf(status: Int): EngineAvailability = when (status) {
        FeatureStatus.AVAILABLE -> EngineAvailability.AVAILABLE
        FeatureStatus.DOWNLOADABLE -> EngineAvailability.DOWNLOADABLE
        FeatureStatus.DOWNLOADING -> EngineAvailability.DOWNLOADING
        else -> EngineAvailability.UNAVAILABLE
    }

    /** Maps an ML Kit failure onto a platform-neutral reason the UI can explain. */
    private fun reasonFor(error: GenAiException): InferenceUnavailableReason =
        when (error.errorCode) {
            GenAiException.ErrorCode.AICORE_INCOMPATIBLE ->
                InferenceUnavailableReason.RUNTIME_MISSING
            GenAiException.ErrorCode.NOT_AVAILABLE ->
                InferenceUnavailableReason.RUNTIME_MISSING
            GenAiException.ErrorCode.NOT_SUPPORTED ->
                InferenceUnavailableReason.DEVICE_UNSUPPORTED
            GenAiException.ErrorCode.FEATURE_NOT_FOUND ->
                InferenceUnavailableReason.DEVICE_UNSUPPORTED
            GenAiException.ErrorCode.NEEDS_SYSTEM_UPDATE ->
                InferenceUnavailableReason.OS_VERSION_UNSUPPORTED
            GenAiException.ErrorCode.PER_APP_BATTERY_USE_QUOTA_EXCEEDED ->
                InferenceUnavailableReason.QUOTA_EXCEEDED
            GenAiException.ErrorCode.BACKGROUND_USE_BLOCKED ->
                InferenceUnavailableReason.BACKGROUND_BLOCKED
            GenAiException.ErrorCode.NOT_ENOUGH_DISK_SPACE ->
                InferenceUnavailableReason.NOT_ENOUGH_DISK_SPACE
            GenAiException.ErrorCode.BUSY ->
                InferenceUnavailableReason.TEMPORARY_ERROR
            else -> InferenceUnavailableReason.UNKNOWN
        }

    private fun summaryFor(availability: EngineAvailability): String = when (availability) {
        EngineAvailability.AVAILABLE ->
            "Modelo Gemini Nano disponible en el dispositivo."
        EngineAvailability.DOWNLOADABLE ->
            "El modelo Gemini Nano aún no está descargado. Descárgalo para usarlo sin conexión."
        EngineAvailability.DOWNLOADING ->
            "El modelo Gemini Nano se está descargando."
        EngineAvailability.UNAVAILABLE ->
            InferenceUnavailableExplainer.explain(InferenceUnavailableReason.DEVICE_UNSUPPORTED)
    }
}
