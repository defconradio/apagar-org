package org.apagar.shared.data.service

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.apagar.shared.domain.service.ModelDownloadQueue
import org.apagar.shared.domain.service.PendingModel

internal class AndroidModelDownloads(
    private val stores: () -> List<LocalModelStore>,
    private val usableSpace: () -> Long,
) : ModelDownloadQueue() {
    override suspend fun usableBytes() = withContext(Dispatchers.IO) { usableSpace() }

    override suspend fun pending() = withContext(Dispatchers.IO) {
        stores().distinctBy { it.file }.filterNot { it.isDownloaded() }.map { store ->
            val runtime = if (store.option.isGguf) "llama.cpp" else "LiteRT-LM"
            val name = "${store.option.displayName} · $runtime"
            PendingModel(store.option.id, name, store.remainingBytes) { report ->
                withContext(Dispatchers.IO) { ModelDownloader.download(store.url(), store.file, store.option, report) }
            }
        }
    }
}
