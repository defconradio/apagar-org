package org.apagar.shared.data.service

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import org.apagar.shared.domain.model.DeviceSupport
import org.apagar.shared.domain.model.DownloadOutcome
import org.apagar.shared.domain.model.EngineAvailability
import org.apagar.shared.domain.model.InferenceUnavailableReason
import org.apagar.shared.domain.model.LlmGenerationResult
import org.apagar.shared.domain.model.LocalModelChooser
import org.apagar.shared.domain.model.LocalModelMenu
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
        reason = InferenceUnavailableReason.DEVICE_UNSUPPORTED,
    )

    /**
     * Reports the platform model as unavailable rather than nothing at all, so the chooser on
     * Desktop and iOS explains that this platform has no on-device model instead of appearing
     * broken.
     */
    override suspend fun modelMenu(): LocalModelMenu = LocalModelChooser.platformMenu(support())

    override suspend fun downloadModel(onProgress: (Float?) -> Unit): DownloadOutcome =
        DownloadOutcome.NotAvailable

    /** Emits nothing: callers treat an empty stream as [LlmGenerationResult.ModelUnavailable]. */
    override fun generateStream(prompt: String, tokenBudget: Int): Flow<String> = flow { }
}
