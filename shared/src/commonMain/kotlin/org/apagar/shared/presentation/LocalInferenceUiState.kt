package org.apagar.shared.presentation

import org.apagar.shared.domain.model.DeviceSupport
import org.apagar.shared.domain.model.EngineAvailability

/**
 * State for the local-only inference screen. [support] carries the user-facing availability summary
 * and whether a download can be triggered; [notice] carries an actionable message for the
 * non-success generation outcomes (model unavailable, prompt over budget, failure).
 */
data class LocalInferenceUiState(
    val support: DeviceSupport = DeviceSupport(
        availability = EngineAvailability.UNAVAILABLE,
        summary = "Comprobando disponibilidad del modelo local…",
    ),
    val prompt: String = "",
    val isRunning: Boolean = false,
    val isDownloading: Boolean = false,
    val downloadProgress: Float? = null,
    val output: String? = null,
    val notice: String? = null,
)
