package org.apagar.shared.data.service

import org.apagar.shared.domain.model.EngineAvailability
import org.apagar.shared.domain.model.LlmGenerationResult
import org.apagar.shared.domain.service.LlmEngine

/**
 * Deterministic, network-free engine used by JVM unit tests and by targets without an on-device
 * model (Desktop JVM, iOS). It reports the model as unavailable, so callers exercise the same
 * "no local model" path the real engines use without needing a device.
 */
class StubLlmEngine : LlmEngine {

    override suspend fun checkAvailability(): EngineAvailability = EngineAvailability.UNAVAILABLE

    override suspend fun generate(prompt: String, tokenBudget: Int): LlmGenerationResult =
        LlmGenerationResult.ModelUnavailable
}
