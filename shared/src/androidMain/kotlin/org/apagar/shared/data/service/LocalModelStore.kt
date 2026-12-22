package org.apagar.shared.data.service

import android.content.Context
import java.io.File
import org.apagar.shared.domain.model.LocalModelOption

/**
 * Owns the model file inside the app's private storage.
 *
 * The model is large — hundreds of megabytes to a few gigabytes — so where it lives, whether it is
 * fully downloaded and how to reclaim the space are all handled in one place.
 */
class LocalModelStore(
    context: Context,
    private val option: LocalModelOption,
    private val downloadUrl: String,
) {
    private val directory = context.filesDir

    /** The model file, once it is fully downloaded. */
    val file: File = File(directory, option.fileName)

    /** The in-progress file the download writes to. */
    private val partialFile: File = File(directory, "${option.fileName}.part")

    /** True when the model is fully downloaded and ready to load. */
    fun isDownloaded(): Boolean = file.isFile && file.length() > 0L

    /** The URL the model is fetched from. */
    fun url(): String = downloadUrl

    /**
     * Removes the model and any partial download, reclaiming the space.
     *
     * The caller must release the runtime first: a model file that is still mapped cannot be
     * deleted on some platforms.
     */
    fun delete(): Boolean {
        val removed = !file.exists() || file.delete()
        val partialRemoved = !partialFile.exists() || partialFile.delete()
        return removed && partialRemoved
    }
}
