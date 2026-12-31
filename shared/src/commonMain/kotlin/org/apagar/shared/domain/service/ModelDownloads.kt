package org.apagar.shared.domain.service

import kotlin.math.roundToInt
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.apagar.shared.domain.model.CommunityEdition
import org.apagar.shared.domain.model.DownloadOutcome
import org.apagar.shared.domain.model.LocalModelCatalogue

data class DownloadPlan(
    val count: Int,
    val remainingBytes: Long,
    val availableBytes: Long,
    val includesCommunity: Boolean,
    val includesMedGemma: Boolean,
) {
    val fits get() = remainingBytes <= availableBytes
}

data class ModelDownloadProgress(val name: String, val index: Int, val total: Int, val percent: Int?)

/** Optional bulk operation for platforms that can check space and fetch files without selecting them. */
interface ModelDownloads {
    suspend fun preview(): DownloadPlan
    suspend fun downloadAll(plan: DownloadPlan, progress: (ModelDownloadProgress) -> Unit): DownloadOutcome
}

internal data class PendingModel(
    val id: String,
    val name: String,
    val bytes: Long,
    val fetch: suspend ((Float?) -> Unit) -> DownloadOutcome,
)

private const val FULL_PERCENT = 100

internal abstract class ModelDownloadQueue : ModelDownloads {
    protected abstract suspend fun pending(): List<PendingModel>
    protected abstract suspend fun usableBytes(): Long

    private fun planFor(files: List<PendingModel>, free: Long) = DownloadPlan(
        count = files.size,
        remainingBytes = files.sumOf { it.bytes },
        availableBytes = free,
        includesCommunity = files.any { CommunityEdition.byId(it.id) != null },
        includesMedGemma = files.any { it.id == LocalModelCatalogue.MEDGEMMA_2_E4B.id },
    )

    override suspend fun preview() = planFor(pending(), usableBytes())

    override suspend fun downloadAll(
        plan: DownloadPlan,
        progress: (ModelDownloadProgress) -> Unit,
    ): DownloadOutcome {
        val files = pending().sortedBy { it.bytes }
        if (planFor(files, plan.availableBytes) != plan) {
            return DownloadOutcome.Failed("La lista de descargas cambió. Vuelve a revisarla.")
        }
        var remaining = plan.remainingBytes
        var result: DownloadOutcome = DownloadOutcome.Completed
        for ((index, file) in files.withIndex()) {
            currentCoroutineContext().ensureActive()
            val status = ModelDownloadProgress(file.name, index + 1, files.size, 0)
            result = transfer(file, remaining) { progress(status.copy(percent = it)) }
            if (result != DownloadOutcome.Completed) break
            remaining -= file.bytes
        }
        return result
    }

    private suspend fun transfer(file: PendingModel, remaining: Long, report: (Int?) -> Unit): DownloadOutcome {
        if (usableBytes() < remaining) {
            return DownloadOutcome.Failed("No hay espacio suficiente para las descargas pendientes.")
        }
        report(0)
        val result = file.fetch { fraction ->
            report(fraction?.let { (it.coerceIn(0f, 1f) * FULL_PERCENT).roundToInt() })
        }
        return if (result is DownloadOutcome.Failed) DownloadOutcome.Failed("${file.name}: ${result.message}")
        else result
    }
}
