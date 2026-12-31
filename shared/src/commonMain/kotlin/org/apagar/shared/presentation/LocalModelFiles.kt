package org.apagar.shared.presentation

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.apagar.shared.domain.model.DownloadOutcome
import org.apagar.shared.domain.usecase.PrepareLocalInferenceUseCase

/**
 * Drives the download and the removal of the on-device model file.
 *
 * The model is hundreds of megabytes to a few gigabytes, so both operations are long-running and
 * need the UI to show progress or a busy state. Keeping them here keeps the ViewModel focused on
 * the conversation itself.
 */
class LocalModelFiles(
    private val scope: CoroutineScope,
    private val useCase: PrepareLocalInferenceUseCase,
    private val onStateChange: (action: ModelFileAction?, progress: Float?) -> Unit,
    private val onNotice: (String?) -> Unit,
    private val onCompleted: suspend (ModelFileAction) -> Unit,
) {
    fun run(action: ModelFileAction, unavailableMessage: String) {
        onStateChange(action, if (action == ModelFileAction.DOWNLOAD) 0f else null)
        scope.launch {
            try {
                val outcome = when (action) {
                    ModelFileAction.DOWNLOAD -> useCase.downloadModel { onStateChange(action, it) }
                    is ModelFileAction.Delete -> useCase.deleteModel(action.modelId, action.backend)
                }
                // Publish the loading stage before dropping the download flag, keeping one setup window.
                when (outcome) {
                    DownloadOutcome.Completed -> {
                        onCompleted(action)
                        onNotice(null)
                    }
                    DownloadOutcome.NotAvailable -> onNotice(unavailableMessage)
                    is DownloadOutcome.Failed -> onNotice(outcome.message)
                }
            } finally {
                onStateChange(null, null)
            }
        }
    }
}
