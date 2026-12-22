package org.apagar.shared.domain.model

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
    /**
     * Bytes the effective model occupies on disk, or null when it is not downloaded.
     *
     * Null for a platform-provided model, which the app neither downloads nor can delete.
     */
    val effectiveModelBytes: Long? = null,
) {
    /** True when the runtime offers no choice at all. */
    val isEmpty: Boolean get() = choices.isEmpty()

    /** The entry that will answer, or null when nothing can run. */
    val effective: ModelChoice? get() = choices.firstOrNull { it.id == effectiveId }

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
}
