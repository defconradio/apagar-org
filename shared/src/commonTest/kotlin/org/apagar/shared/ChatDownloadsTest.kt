package org.apagar.shared

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.apagar.shared.domain.model.BackendPreference
import org.apagar.shared.domain.model.BrowserBackends
import org.apagar.shared.domain.model.BrowserVariant
import org.apagar.shared.domain.model.DownloadOutcome
import org.apagar.shared.domain.model.InferenceBackend
import org.apagar.shared.domain.model.LocalModelMenu
import org.apagar.shared.domain.model.ModelChoice
import org.apagar.shared.domain.model.downloadLabel
import org.apagar.shared.domain.service.DownloadPlan
import org.apagar.shared.domain.service.ModelDownloadProgress
import org.apagar.shared.domain.service.ModelDownloadQueue
import org.apagar.shared.domain.service.ModelDownloads
import org.apagar.shared.domain.service.PendingModel
import org.apagar.shared.presentation.ChatDownloads
import org.apagar.shared.presentation.LocalInferenceUiState

class ChatDownloadsTest {
    @Test
    fun browserQuotaIsRecheckedAfterConsentAndBeforeEachFile() = runTest {
        var free = 10_662_943_626L
        var requests = 0
        val fetched = mutableListOf<Long>()
        val queue = object : ModelDownloadQueue() {
            override val estimatedQuota = true
            override suspend fun usableBytes() = free
            override suspend fun requestPersistence() { requests++ }
            override suspend fun pending() = listOf(
                3_427_874_272L, 3_106_738_272L, 1_107_409_472L, 1_107_408_832L, 806_058_272L,
                396_705_472L, 396_704_704L, 253_115_520L, 253_115_424L,
            ).filterNot { it in fetched }.map { size ->
                PendingModel(size.toString(), "GGUF", size) {
                    fetched.add(size)
                    free -= size
                    DownloadOutcome.Completed
                }
            }
        }
        val plan = queue.preview()
        assertEquals(192_186_614L, plan.remainingBytes - plan.availableBytes)
        assertTrue(plan.canStart)
        assertFalse(plan.fits)
        assertEquals(8, plan.estimatedCount)
        assertEquals(0, requests)
        assertIs<DownloadOutcome.Failed>(queue.downloadAll(plan) {})
        assertEquals(1, requests)
        assertEquals(8, fetched.size)
        assertEquals(3_106_738_272L, fetched.last())
        free = 10_737_418_240L
        assertEquals(DownloadOutcome.Completed, queue.downloadAll(queue.preview()) {})
        assertEquals(9, fetched.distinct().size)
        assertEquals(3_427_874_272L, fetched.last())
        assertEquals(1, requests)
    }

    @Test
    fun pauseKeepsTheDraftAndRefreshesCompletedFilesWithoutASecondBatch() = runTest {
        val state = MutableStateFlow(LocalInferenceUiState(prompt = "Unsent draft"))
        val started = CompletableDeferred<Unit>()
        val refreshed = CompletableDeferred<Unit>()
        var count = 0
        val downloads = object : ModelDownloads {
            override suspend fun preview() = DownloadPlan(2, 30L, 50L, false, false)
            override suspend fun downloadAll(
                plan: DownloadPlan,
                progress: (ModelDownloadProgress) -> Unit,
            ): DownloadOutcome {
                count++
                progress(ModelDownloadProgress("Qwen", 2, 2, 40))
                started.complete(Unit)
                awaitCancellation()
            }
        }
        val action = ChatDownloads(this, state, downloads, { _, _ -> error("Unexpected delete") }) {
            refreshed.complete(Unit)
        }
        val plan = action.preview()
        action.start(plan.copy(availableBytes = 5))
        assertFalse(state.value.isBusy)
        action.start(plan)
        action.start(plan)
        started.await()
        assertTrue(state.value.isBusy)
        assertEquals(40, assertNotNull(state.value.batchProgress).percent)
        action.pause()
        refreshed.await()
        assertNull(state.value.batchProgress)
        assertEquals(1, count)
        assertEquals("Unsent draft", state.value.prompt)
    }

    @Test
    fun removalOnlyTargetsConfirmedAppFilesIncludingInactiveBackendsAndEditions() = runTest {
        val cpu = InferenceBackend.WASM_CPU
        val gpu = InferenceBackend.WEBGPU
        val variants = BrowserBackends(
            BackendPreference.AUTO, gpu, BrowserVariant(cpu, 30, true, null), BrowserVariant(gpu, 40, true, null),
        )
        val model = ModelChoice("qwen", "Qwen", "", true, isAppOwned = true, downloadedBytes = 40, backends = variants)
        val edition = model.copy(id = "edition", backends = null, downloadedBytes = 25)
        val nano = model.copy(id = "nano", isAppOwned = false)
        val menu = LocalModelMenu(listOf(nano, model, edition, edition.copy(id = "missing", downloadedBytes = null)))
        val state = MutableStateFlow(LocalInferenceUiState(prompt = "Keep", modelMenu = menu))
        val removed = mutableListOf<Pair<String, InferenceBackend?>>()
        val refreshed = CompletableDeferred<Unit>()
        val queue = object : ModelDownloadQueue() {
            override suspend fun usableBytes() = 0L
            override suspend fun pending() = emptyList<PendingModel>()
        }
        val actions = ChatDownloads(this, state, queue, { id, backend ->
            removed.add(id to backend)
            DownloadOutcome.Completed
        }) { refreshed.complete(Unit) }
        assertEquals(95L, menu.installedFiles.sumOf { it.bytes })
        actions.removeAll(menu.installedFiles.drop(1))
        assertFalse(state.value.isDeleting)
        actions.removeAll(menu.installedFiles)
        actions.removeAll(menu.installedFiles)
        refreshed.await()
        assertEquals(listOf("qwen" to cpu, "qwen" to gpu, "edition" to null), removed.toList())
        assertFalse(state.value.isDeleting)
        assertEquals("Keep", state.value.prompt)
    }

    @Test
    fun pickerUsesDecimalUnitsAndSpanishNumbersForBothStates() {
        assertEquals("Por descargar · 253 MB", downloadLabel(253_115_424L, false))
        assertEquals("Descargado · 1,11 GB", downloadLabel(1_107_409_472L, true))
        assertEquals("Por descargar · 22,24 GB", downloadLabel(22_242_396_576L, false))
    }
}
