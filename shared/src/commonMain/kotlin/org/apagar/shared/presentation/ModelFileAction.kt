package org.apagar.shared.presentation

/**
 * What the user asked for when it comes to the on-device model file.
 *
 * Downloading and deleting are the two ways the file changes on disk. They share one entry point
 * in the ViewModel because they also share the busy state: a second operation started while the
 * first is running would fight over the same file.
 */
enum class ModelFileAction {
    /** Fetch the model into the app's private storage. */
    DOWNLOAD,

    /** Remove the model, reclaiming the space it occupies. */
    DELETE,
}
