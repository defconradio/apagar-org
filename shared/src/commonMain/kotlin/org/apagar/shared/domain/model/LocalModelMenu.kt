package org.apagar.shared.domain.model

data class CpuTiming(
    val threads: Int,
    val loadMs: Int?,
    val firstMs: Int,
    val decodeRate: Float?,
    val encodeMs: Int?,
    val prefillMs: Int?,
)

/** Zero selects the automatic thread policy. The browser may expose fewer cores than the host. */
data class CpuSettings(
    val available: Int,
    val sharedMemory: Boolean,
    val requested: Int,
    val automatic: Int = ((available + 1) / 2).coerceIn(1, MAX_THREADS),
) {
    val threads: Int get() = if (sharedMemory) requested.takeIf { it > 0 } ?: automatic else 1

    fun supports(count: Int): Boolean =
        count in 0..1 || (sharedMemory && count in 2..MAX_THREADS && count <= available)

    companion object {
        const val MAX_THREADS = 4
    }
}

/**
 * Everything the user can choose from, and what is actually running.
 *
 * The two belong together: listing the options and reporting which one will answer are two views of
 * the same question, and asking the engine for them separately could observe the choice before and
 * after a switch.
 */
data class LocalModelMenu(
    /** The entries to show, platform model first, then the downloadable files. */
    val choices: List<ModelChoice> = emptyList(),
    /**
     * The entry that will answer the next prompt.
     *
     * Null when nothing can run. This is the *effective* model, not the pinned one: with no pin the
     * device picks for itself, and the user still needs to see what it picked.
     */
    val effectiveId: String? = null,
    val cpuSettings: CpuSettings? = null,
    /** Null when this model and runtime do not support switching reasoning on and off. */
    val thinking: Boolean? = null,
) {
    /** True when the runtime offers no choice at all. */
    val isEmpty: Boolean get() = choices.isEmpty()

    /** The entry that will answer, or null when nothing can run. */
    val effective: ModelChoice? get() = choices.firstOrNull { it.id == effectiveId }
    val effectiveModelBytes: Long? get() = effective?.downloadedBytes

    /**
     * The entry the collapsed trigger should describe.
     *
     * Falls back to the first choice when nothing can run, so the trigger shows the reason the
     * device is stuck — a missing AICore, not enough memory — without the user having to open the
     * menu to find out.
     */
    val headline: ModelChoice? get() = effective ?: choices.firstOrNull()

    /** The name of the model that will answer, or null when nothing can run. */
    val effectiveName: String? get() = effective?.displayName

    /** One removal per installed file, including inactive runtimes and community editions. */
    val installedFiles: List<InstalledModelFile>
        get() = choices.filter { it.canDelete }.flatMap { model ->
            model.backends?.installed?.map { InstalledModelFile(model.id, it.backend, it.bytes) }
                ?: listOf(InstalledModelFile(model.id, null, checkNotNull(model.downloadedBytes)))
        }
}

data class InstalledModelFile(val id: String, val backend: InferenceBackend?, val bytes: Long)
