package org.apagar.shared.domain.service

import kotlinx.coroutines.flow.Flow
import org.apagar.shared.domain.model.DeviceSupport
import org.apagar.shared.domain.model.DownloadOutcome

/**
 * Port for on-device (local-only) LLM inference. Implementations live in platform source sets and must
 * never perform a network call for inference: when the on-device model is absent, [generateStream]
 * emits nothing and the caller reports the model as unavailable rather than falling back to a remote
 * model.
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
     * Runs [prompt] on the on-device model, emitting **cumulative** snapshots of the generated text as
     * they arrive: every emission is the full response produced so far, so a renderer can replace its
     * output without tracking deltas.
     *
     * Emits nothing when the model is not available, and emits a single blank snapshot when the model
     * responded without producing text. [tokenBudget] is the maximum number of prompt tokens the caller
     * is willing to spend; implementations that can enforce it should.
     *
     * Streaming matters for perceived latency: waiting for the complete response before rendering
     * leaves the screen empty for seconds.
     */
    fun generateStream(prompt: String, tokenBudget: Int): Flow<String>

    /**
     * Optional hint that a request is imminent, so the platform can load the model out of band and
     * shorten the first response's time-to-first-token. Default is a no-op for engines without a
     * warm-up primitive.
     */
    suspend fun warmUp() = Unit

    /**
     * Releases platform resources held for inference (AICore client, pre-warmed browser session).
     * Default is a no-op for engines that hold none.
     */
    fun close() = Unit
}
