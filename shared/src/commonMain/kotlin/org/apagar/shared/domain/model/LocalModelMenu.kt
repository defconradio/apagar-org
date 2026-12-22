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
    /**
     * The device's total RAM, used to work out which options it can actually run.
     *
     * Zero means "unknown", in which case every option is offered without a RAM verdict.
     */
    val deviceMemoryBytes: Long = 0L,
) {
    /** True when the runtime offers no choice at all. */
    val isEmpty: Boolean get() = options.isEmpty()

    /**
     * True when this device has enough RAM to host [option].
     *
     * A model that does not fit would be killed by the kernel mid-generation, so it is offered
     * only with a clear warning, never as a silent choice.
     */
    fun fits(option: LocalModelOption): Boolean =
        deviceMemoryBytes <= 0L || deviceMemoryBytes >= option.minTotalMemoryBytes
}
