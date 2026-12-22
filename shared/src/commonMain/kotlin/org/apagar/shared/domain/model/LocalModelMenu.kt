package org.apagar.shared.domain.model

/**
 * What the user can choose from, and what they chose.
 *
 * The two belong together: listing the options and reading the pinned one are two views of the
 * same question, and asking the engine for them separately could observe the choice before and
 * after a switch.
 */
data class LocalModelMenu(
    /** The options on offer, best first. Empty when the runtime exposes no choice. */
    val options: List<LocalModelOption> = emptyList(),
    /** The id of the pinned option, or null when the device decides for itself. */
    val selectedId: String? = null,
) {
    /** True when the runtime offers no choice at all. */
    val isEmpty: Boolean get() = options.isEmpty()
}
