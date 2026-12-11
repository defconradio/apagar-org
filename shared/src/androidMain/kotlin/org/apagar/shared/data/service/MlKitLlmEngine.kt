package org.apagar.shared.data.service

import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import io.github.aakira.napier.Napier
import kotlinx.coroutines.flow.collect
import org.apagar.shared.domain.model.DeviceSupport
import org.apagar.shared.domain.model.DownloadOutcome
import org.apagar.shared.domain.model.EngineAvailability
import org.apagar.shared.domain.model.LlmGenerationResult
import org.apagar.shared.domain.service.LlmEngine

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
class MlKitLlmEngine : LlmEngine {

    private val modelRef = lazy { Generation.getClient() }
    private val model: GenerativeModel get() = modelRef.value

    override suspend fun support(): DeviceSupport {
        val availability = try {
            availabilityOf(model.checkStatus())
        } catch (e: GenAiException) {
            Napier.w("No se pudo consultar AICore", e)
            return DeviceSupport(
                availability = EngineAvailability.UNAVAILABLE,
                summary = "No se pudo consultar AICore en este dispositivo " +
                    "(se requiere un dispositivo compatible con Gemini Nano).",
            )
        }
        return DeviceSupport(
            availability = availability,
            summary = summaryFor(availability),
            canDownload = availability == EngineAvailability.DOWNLOADABLE,
        )
    }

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

    override suspend fun generate(prompt: String, tokenBudget: Int): LlmGenerationResult {
        if (support().availability != EngineAvailability.AVAILABLE) {
            return LlmGenerationResult.ModelUnavailable
        }
        return try {
            val text = model.generateContent(prompt).candidates.firstOrNull()?.text
            if (text.isNullOrBlank()) {
                LlmGenerationResult.Failed("El modelo devolvió una respuesta vacía")
            } else {
                LlmGenerationResult.Success(text)
            }
        } catch (e: GenAiException) {
            Napier.w("generateContent falló", e)
            LlmGenerationResult.Failed(e.message ?: "Falló la inferencia en el dispositivo")
        }
    }

    /** Releases the AICore client; call when the owning ViewModel is destroyed. */
    fun close() {
        if (modelRef.isInitialized()) model.close()
    }

    private fun availabilityOf(status: Int): EngineAvailability = when (status) {
        FeatureStatus.AVAILABLE -> EngineAvailability.AVAILABLE
        FeatureStatus.DOWNLOADABLE -> EngineAvailability.DOWNLOADABLE
        FeatureStatus.DOWNLOADING -> EngineAvailability.DOWNLOADING
        else -> EngineAvailability.UNAVAILABLE
    }

    private fun summaryFor(availability: EngineAvailability): String = when (availability) {
        EngineAvailability.AVAILABLE ->
            "Modelo Gemini Nano disponible en el dispositivo."
        EngineAvailability.DOWNLOADABLE ->
            "El modelo Gemini Nano aún no está descargado. Descárgalo para usarlo sin conexión."
        EngineAvailability.DOWNLOADING ->
            "El modelo Gemini Nano se está descargando."
        EngineAvailability.UNAVAILABLE ->
            "Este dispositivo no admite Gemini Nano (requiere Pixel 9/10, Galaxy S24/S25 " +
                "o similar con AICore)."
    }
}
