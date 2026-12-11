package org.apagar.shared.domain.service

import org.apagar.shared.domain.model.EngineAvailability
import org.apagar.shared.domain.model.LlmGenerationResult

/**
 * Port for on-device (local-only) LLM inference. Implementations live in platform source sets and
 * must never perform a network call: when the on-device model is absent, [generate] returns
 * [LlmGenerationResult.ModelUnavailable] rather than falling back to a remote model.
 */
interface LlmEngine {

    /** Reports whether the on-device model can run on this device right now. */
    suspend fun checkAvailability(): EngineAvailability

    /**
     * Runs [prompt] on the on-device model. [tokenBudget] is the maximum number of prompt tokens the
     * caller is willing to spend; implementations that can enforce it should.
     */
    suspend fun generate(prompt: String, tokenBudget: Int): LlmGenerationResult
}
