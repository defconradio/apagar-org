package org.apagar.shared.data.service

import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import io.github.aakira.napier.Napier
import org.apagar.shared.domain.model.EngineAvailability
import org.apagar.shared.domain.model.LlmGenerationResult
import org.apagar.shared.domain.service.LlmEngine

/**
 * Android on-device engine backed by ML Kit's GenAI Prompt API (`com.google.mlkit:genai-prompt`),
 * which runs Gemini Nano through the AICore system service. No network access: when AICore reports
 * the model as anything other than available, [generate] returns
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

    override suspend fun checkAvailability(): EngineAvailability =
        try {
            availabilityOf(model.checkStatus())
        } catch (e: GenAiException) {
            Napier.w("No se pudo consultar AICore", e)
            EngineAvailability.UNAVAILABLE
        }

    private fun availabilityOf(status: Int): EngineAvailability = when (status) {
        FeatureStatus.AVAILABLE -> EngineAvailability.AVAILABLE
        FeatureStatus.DOWNLOADABLE -> EngineAvailability.DOWNLOADABLE
        FeatureStatus.DOWNLOADING -> EngineAvailability.DOWNLOADING
        else -> EngineAvailability.UNAVAILABLE
    }

    override suspend fun generate(prompt: String, tokenBudget: Int): LlmGenerationResult {
        if (checkAvailability() != EngineAvailability.AVAILABLE) {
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
}
