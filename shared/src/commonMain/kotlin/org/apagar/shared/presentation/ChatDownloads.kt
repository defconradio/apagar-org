package org.apagar.shared.presentation

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.apagar.shared.domain.model.DownloadOutcome
import org.apagar.shared.domain.model.InferenceBackend
import org.apagar.shared.domain.model.InstalledModelFile
import org.apagar.shared.domain.service.DownloadPlan
import org.apagar.shared.domain.service.ModelDownloadProgress
import org.apagar.shared.domain.service.ModelDownloads

/** A batch belongs to the chat, not the settings dialog. Closing the dialog keeps it running. */
class ChatDownloads(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<LocalInferenceUiState>,
    private val downloads: ModelDownloads,
    private val remove: suspend (String, InferenceBackend?) -> DownloadOutcome,
    private val refresh: suspend () -> Unit,
) {
    private var job: Job? = null

    suspend fun preview() = downloads.preview()

    fun start(plan: DownloadPlan) {
        val unavailable = state.value.isBusy || state.value.isPreparing
        if (unavailable || !plan.fits || plan.count == 0) return
        val initial = ModelDownloadProgress("Comprobando espacio…", 0, plan.count, null)
        state.update { it.copy(batchProgress = initial, notice = null) }
        job = scope.launch {
            var message = "Descarga en pausa. Puedes reanudarla en Ajustes del chat."
            try {
                val outcome = downloads.downloadAll(plan) { progress ->
                    state.update { it.copy(batchProgress = progress) }
                }
                message = when (outcome) {
                    DownloadOutcome.Completed -> "Todos los modelos compatibles están descargados."
                    DownloadOutcome.NotAvailable -> "No hay modelos disponibles para descargar."
                    is DownloadOutcome.Failed -> outcome.message
                }
            } finally {
                // Refresh even after a pause: earlier files may already have finished.
                if (scope.isActive) scope.launch {
                    state.update { it.copy(notice = message) }
                    try {
                        refresh()
                    } finally {
                        state.update { it.copy(batchProgress = null) }
                    }
                }
            }
        }
    }

    fun pause() = job?.cancel()

    fun removeAll(confirmed: List<InstalledModelFile>) {
        val current = state.value
        if (current.isBusy || current.isPreparing) return
        if (confirmed.isEmpty() || current.modelMenu.installedFiles != confirmed) return
        state.update { it.copy(isDeleting = true, notice = null) }
        scope.launch {
            try {
                val failed = confirmed.count { remove(it.id, it.backend) != DownloadOutcome.Completed }
                refresh()
                val message = if (failed == 0) "Se eliminaron los modelos descargados."
                else "Archivos que no se pudieron eliminar: $failed."
                state.update { it.copy(notice = message) }
            } finally {
                state.update { it.copy(isDeleting = false) }
            }
        }
    }
}
