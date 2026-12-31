package org.apagar.shared.domain.model

/**
 * One row in the model chooser.
 *
 * A choice is either a model the *platform* provides — Gemini Nano, which the operating system
 * installs and manages — or a model *file* the app downloads itself. Both appear in the same list
 * so the user can see everything the app could run, including what it cannot and why.
 *
 * An entry is never hidden because it is unusable: hiding it leaves the user wondering whether the
 * model is missing or the app is broken. It is shown disabled, with [blockedReason] saying what
 * stands in the way.
 */
data class ModelChoice(
    /** Stable identifier, passed back to select the entry. */
    val id: String,
    /** Name shown to the user. */
    val displayName: String,
    /** One line under the name: size, memory requirement, or where the model comes from. */
    val subtitle: String,
    /** False when this device cannot select the model; its requirements are still accessible. */
    val enabled: Boolean,
    /** Why the entry cannot be used, shown in place of the subtitle when [enabled] is false. */
    val blockedReason: String? = null,
    /**
     * True when the model is a file this app downloads and stores, rather than one the platform
     * provides.
     *
     * Only an app-owned model can be fetched or deleted: Gemini Nano lives inside the system
     * service, so offering a download or a delete button for it would do nothing.
     */
    val isAppOwned: Boolean = false,
    /** Compatibility guidance, separate from the actual failure reported by this device. */
    val requirements: List<String> = emptyList(),
    val downloadedBytes: Long? = null,
    val backends: BrowserBackends? = null,
) {
    val edition: CommunityEdition? get() = CommunityEdition.byId(id)

    val canDelete: Boolean
        get() = isAppOwned && ((downloadedBytes ?: 0L) > 0L || !backends?.installed.isNullOrEmpty())
}

/**
 * The model the platform itself provides.
 *
 * Nano is not a file this app owns: it lives inside the `com.google.android.aicore` system service
 * on Android, and inside Chrome on the web. The platform manages its download and storage.
 */
object PlatformModel {
    /** Identifier for the platform-provided model. */
    const val ID = "gemini-nano"

    /** Name shown for the platform-provided model. */
    const val DISPLAY_NAME = "Gemini Nano"
}
