package org.apagar.shared.data.service

import kotlinx.browser.localStorage
import org.apagar.shared.domain.model.LocalModelSelection
import org.apagar.shared.domain.repository.LocalModelSelectionRepository

internal object WebModelSelection : LocalModelSelectionRepository {
    private const val KEY = "apagar.web.model"
    private const val THREADS = "apagar.web.cpuThreads"
    private const val PROMPT = "apagar.web.globalPrompt"

    fun globalPrompt(): String = runCatching { localStorage.getItem(PROMPT) }.getOrNull().orEmpty()

    fun saveGlobalPrompt(value: String): Boolean = runCatching {
        if (value.isEmpty()) localStorage.removeItem(PROMPT) else localStorage.setItem(PROMPT, value)
    }.isSuccess

    fun threads(): Int = runCatching { localStorage.getItem(THREADS)?.toIntOrNull() }.getOrNull() ?: 0

    // Versioned alongside cpu-benchmark.mjs; ignore profiles from a different core count.
    fun tunedThreads(id: String, cores: Int): Int? = runCatching {
        localStorage.getItem("apagar.cpu.v1.$id.$cores")?.toIntOrNull()
    }.getOrNull()

    fun saveThreads(count: Int) {
        runCatching { localStorage.setItem(THREADS, count.toString()) }
    }

    override suspend fun load(): LocalModelSelection? =
        runCatching { localStorage.getItem(KEY)?.let { LocalModelSelection(it) } }.getOrNull()

    override suspend fun save(selection: LocalModelSelection) {
        // Storage may be unavailable in a private tab. The in-memory route still works.
        runCatching {
            val id = selection.modelId
            if (id == null) localStorage.removeItem(KEY) else localStorage.setItem(KEY, id)
        }
    }
}
