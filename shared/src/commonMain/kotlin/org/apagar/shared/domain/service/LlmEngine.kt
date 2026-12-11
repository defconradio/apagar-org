package org.apagar.shared.domain.service

import org.apagar.shared.domain.model.DeviceSupport
import org.apagar.shared.domain.model.DownloadOutcome
import org.apagar.shared.domain.model.LlmGenerationResult

/**
 * Port for on-device (local-only) LLM inference. Implementations live in platform source sets and
 * must never perform a network call for inference: when the on-device model is absent, [generate]
 * returns [LlmGenerationResult.ModelUnavailable] rather than falling back to a remote model.
 */
interface LlmEngine {

    /** Reports whether the on-device model can run here, with a user-facing explanation. */
    suspend fun support(): DeviceSupport

    /**
     * Triggers the model download where supported. [onProgress] receives a 0..1 fraction when the
     * platform reports bytes, or null to signal an indeterminate download.
     */
    suspend fun downloadModel(onProgress: (Float?) -> Unit): DownloadOutcome

    /**
     * Runs [prompt] on the on-device model. [tokenBudget] is the maximum number of prompt tokens the
     * caller is willing to spend; implementations that can enforce it should.
     */
    suspend fun generate(prompt: String, tokenBudget: Int): LlmGenerationResult
}
