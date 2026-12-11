package org.apagar.shared.presentation

import org.apagar.shared.domain.model.EngineAvailability

/**
 * State for the local-only inference screen. [notice] carries an actionable Spanish message for the
 * non-success outcomes (model unavailable, prompt over budget, failure).
 */
data class LocalInferenceUiState(
    val availability: EngineAvailability = EngineAvailability.UNAVAILABLE,
    val prompt: String = "",
    val isRunning: Boolean = false,
    val output: String? = null,
    val notice: String? = null,
)
