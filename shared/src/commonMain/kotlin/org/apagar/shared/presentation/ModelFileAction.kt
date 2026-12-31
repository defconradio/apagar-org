package org.apagar.shared.presentation

import org.apagar.shared.domain.model.InferenceBackend

/**
 * What the user asked for when it comes to the on-device model file.
 *
 * Downloading and deleting are the two ways the file changes on disk. They share one entry point
 * in the ViewModel because they also share the busy state: a second operation started while the
 * first is running would fight over the same file.
 */
sealed interface ModelFileAction {
    /** Fetch the model into the app's private storage. */
    data object DOWNLOAD : ModelFileAction

    /** Remove the model, reclaiming the space it occupies. */
    data class Delete(val modelId: String, val backend: InferenceBackend? = null) : ModelFileAction {
        fun targetsActiveModel(state: LocalInferenceUiState): Boolean =
            modelId == state.selectedModelId && (backend == null || backend == state.support.backend)
    }
}
