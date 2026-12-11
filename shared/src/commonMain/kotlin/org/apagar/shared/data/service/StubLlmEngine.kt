package org.apagar.shared.data.service

import org.apagar.shared.domain.model.DeviceSupport
import org.apagar.shared.domain.model.DownloadOutcome
import org.apagar.shared.domain.model.EngineAvailability
import org.apagar.shared.domain.model.LlmGenerationResult
import org.apagar.shared.domain.service.LlmEngine

/**
 * Deterministic, network-free engine used by JVM unit tests and by targets without an on-device
 * model (Desktop JVM, iOS). It reports the model as unavailable, so callers exercise the same
 * "no local model" path the real engines use without needing a device.
 */
class StubLlmEngine : LlmEngine {

    override suspend fun support(): DeviceSupport = DeviceSupport(
        availability = EngineAvailability.UNAVAILABLE,
        summary = "No hay motor de inferencia local en esta plataforma. " +
            "Pruébalo en la app Android o en Chrome 148+ de escritorio.",
    )

    override suspend fun downloadModel(onProgress: (Float?) -> Unit): DownloadOutcome =
        DownloadOutcome.NotAvailable

    override suspend fun generate(prompt: String, tokenBudget: Int): LlmGenerationResult =
        LlmGenerationResult.ModelUnavailable
}
