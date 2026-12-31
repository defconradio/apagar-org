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
    private val onCompleted: (downloaded: Boolean) -> Unit,
) {
    /** True while a download or a deletion is in flight. */
    var isBusy: Boolean = false
        private set

    /**
     * Downloads the model, reporting byte progress as it goes.
     *
     * The progress is reported as a fraction, so the UI does not have to know the file size.
     */
    fun download(onProgress: (Float?) -> Unit, unavailableMessage: String) {
        if (isBusy) return
        scope.launch {
            isBusy = true
            onStateChange(true, 0f)
            try {
                // Publish the loading stage before dropping the download flag, keeping one setup window.
                report(useCase.downloadModel(onProgress), unavailableMessage, downloaded = true)
            } finally {
                onStateChange(false, null)
                isBusy = false
            }
        }
    }

    /** Removes the model, reclaiming the space it occupies. */
    fun delete(unavailableMessage: String) {
        if (isBusy) return
        scope.launch {
            isBusy = true
            onStateChange(true, null)
            val outcome = useCase.deleteModel()
            onStateChange(false, null)
            isBusy = false
            report(outcome, unavailableMessage, downloaded = false)
        }
    }

    /** Turns a download or deletion outcome into the user-facing message. */
    private fun report(outcome: DownloadOutcome, unavailableMessage: String, downloaded: Boolean) {
        when (outcome) {
            DownloadOutcome.Completed -> {
                onCompleted(downloaded)
                onNotice(null)
            }
            DownloadOutcome.NotAvailable -> onNotice(unavailableMessage)
            is DownloadOutcome.Failed -> onNotice(outcome.message)
        }
    }
}
