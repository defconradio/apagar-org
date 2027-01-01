package org.apagar.shared.data.service

import kotlinx.browser.localStorage
import org.apagar.shared.domain.model.BackendPreference
import org.apagar.shared.domain.model.LocalModelSelection
import org.apagar.shared.domain.repository.LocalModelSelectionRepository

internal object WebBackendPreferences {
    private const val BACKEND = "apagar.web.backend"
    private const val RATE = "apagar.web.decode.v1"

    fun preference(id: String): BackendPreference = runCatching {
        BackendPreference.entries.firstOrNull { it.name == localStorage.getItem("$BACKEND.$id") }
    }.getOrNull() ?: BackendPreference.AUTO

    fun savePreference(id: String, value: BackendPreference) {
        runCatching { localStorage.setItem("$BACKEND.$id", value.name) }
    }

    // GPU and each CPU thread count have separate timing histories. No prompts or replies.
    fun rate(id: String, threads: Int?): Double? = runCatching {
        localStorage.getItem("$RATE.$id.${threads ?: "gpu"}")?.toDoubleOrNull()
            ?.takeIf { it.isFinite() && it > 0 }
    }.getOrNull()

    fun saveRate(id: String, threads: Int?, rate: Double) {
        runCatching { localStorage.setItem("$RATE.$id.${threads ?: "gpu"}", rate.toString()) }
    }
}

internal object WebModelSelection : LocalModelSelectionRepository {
    private const val KEY = "apagar.web.model"
    private const val THREADS = "apagar.web.cpuThreads"
    private const val THINKING = "apagar.web.cpu.thinking"
    private const val PROMPT = "apagar.web.globalPrompt"
    private const val HISTORY_LIMIT = "apagar.web.chatHistoryLimit"

    val historyLimit: Int? get() = runCatching { localStorage.getItem(HISTORY_LIMIT)?.toIntOrNull() }.getOrNull()

    fun saveHistoryLimit(limit: Int): Boolean = runCatching {
        localStorage.setItem(HISTORY_LIMIT, limit.toString())
    }.isSuccess

    fun globalPrompt(): String = runCatching { localStorage.getItem(PROMPT) }.getOrNull().orEmpty()

    fun saveGlobalPrompt(value: String): Boolean = runCatching {
        if (value.isEmpty()) localStorage.removeItem(PROMPT) else localStorage.setItem(PROMPT, value)
    }.isSuccess

    fun threads(): Int = runCatching { localStorage.getItem(THREADS)?.toIntOrNull() }.getOrNull() ?: 0

    fun thinking(id: String): Boolean? =
        runCatching { localStorage.getItem("$THINKING.$id")?.toBooleanStrictOrNull() }.getOrNull()

    fun saveThinking(id: String, enabled: Boolean) {
        runCatching { localStorage.setItem("$THINKING.$id", enabled.toString()) }
    }

    // Versioned alongside cpu-benchmark.mjs; ignore profiles from a different core count.
    fun tunedThreads(id: String, cores: Int): Int? = runCatching {
        localStorage.getItem("apagar.cpu.gguf.v1.$id.$cores")?.toIntOrNull()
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
