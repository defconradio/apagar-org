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
    private val onStateChange: (isBusy: Boolean, progress: Float?) -> Unit,
    private val onNotice: (String?) -> Unit,
    private val onCompleted: () -> Unit,
) {
    /** Turns a download or deletion outcome into the user-facing message. */
    private fun report(outcome: DownloadOutcome, unavailableMessage: String) {
        when (outcome) {
            DownloadOutcome.Completed -> {
                onCompleted()
                onNotice(null)
            }
            DownloadOutcome.NotAvailable -> onNotice(unavailableMessage)
            is DownloadOutcome.Failed -> onNotice(outcome.message)
        }
    }
    /** Downloads the model, reporting byte progress as it goes. */
    fun download(onProgress: (Float?) -> Unit, unavailableMessage: String) {
        scope.launch {
            onStateChange(true, 0f)
            val outcome = useCase.downloadModel { fraction -> onProgress(fraction) }
            onStateChange(false, null)
            report(outcome, unavailableMessage)
        }
    }

    /** Removes the model, reclaiming the space it occupies. */
    fun delete(unavailableMessage: String) {
        scope.launch {
            onStateChange(true, null)
            val outcome = useCase.deleteModel()
            onStateChange(false, null)
            report(outcome, unavailableMessage)
        }
    }
}
