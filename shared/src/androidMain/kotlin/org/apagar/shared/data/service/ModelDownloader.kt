package org.apagar.shared.data.service

import io.github.aakira.napier.Napier
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import org.apagar.shared.domain.model.DownloadOutcome

/**
 * Fetches a large model file into app storage.
 *
 * The download is resumable: a 530 MB transfer over mobile data will be interrupted, and restarting
 * from zero wastes the user's data allowance. A `Range` request continues from whatever was already
 * written, so the partial file is kept and a retry resumes instead of starting over.
 *
 * The bytes land in a `.part` file that is renamed only once the transfer completes, so a
 * half-written file can never be mistaken for a usable model.
 */
internal object ModelDownloader {

    private const val CONNECT_TIMEOUT_MS = 30_000
    private const val READ_TIMEOUT_MS = 60_000
    private const val BUFFER_SIZE = 64 * 1024
    private const val HTTP_OK = 200
    private const val HTTP_PARTIAL = 206

    /** Suffix of the in-progress file; only the completed file is ever loaded. */
    private const val PARTIAL_SUFFIX = ".part"

    suspend fun download(
        url: String,
        target: File,
        onProgress: (Float?) -> Unit,
    ): DownloadOutcome = try {
        transfer(url, partialFileFor(target), onProgress)
    } catch (e: IOException) {
        Napier.w("La descarga del modelo falló", e)
        DownloadOutcome.Failed(e.message ?: "Falló la descarga del modelo")
    }

    private fun partialFileFor(target: File): File =
        File(target.parentFile, target.name + PARTIAL_SUFFIX)

    private fun transfer(url: String, partial: File, onProgress: (Float?) -> Unit): DownloadOutcome {
        val alreadyWritten = partial.lengthIfPresent()
        val connection = openConnection(url, alreadyWritten)
        return try {
            val code = connection.responseCode
            if (code == HTTP_OK || code == HTTP_PARTIAL) {
                writeBody(connection, partial, alreadyWritten, onProgress)
            } else {
                Napier.w("La descarga del modelo falló con HTTP $code")
                DownloadOutcome.Failed("El servidor respondió HTTP $code")
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun openConnection(url: String, alreadyWritten: Long): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            instanceFollowRedirects = true
            if (alreadyWritten > 0L) setRequestProperty("Range", "bytes=$alreadyWritten-")
        }

    /**
     * Streams the response body into [partial] and promotes it on success.
     *
     * A server that ignores the `Range` header answers 200 and resends the whole body, so any bytes
     * already on disk are discarded first — appending them would produce a corrupt file.
     */
    private fun writeBody(
        connection: HttpURLConnection,
        partial: File,
        alreadyWritten: Long,
        onProgress: (Float?) -> Unit,
    ): DownloadOutcome {
        val resuming = connection.responseCode == HTTP_PARTIAL && alreadyWritten > 0L
        if (!resuming && partial.isFile) partial.delete()

        val remaining = connection.contentLengthLong
        val total = if (remaining <= 0L) -1L else remaining + (if (resuming) alreadyWritten else 0L)
        var written = if (resuming) alreadyWritten else 0L

        connection.inputStream.use { source ->
            FileOutputStream(partial, resuming).use { sink ->
                val buffer = ByteArray(BUFFER_SIZE)
                var read = source.read(buffer)
                while (read >= 0) {
                    sink.write(buffer, 0, read)
                    written += read
                    onProgress(if (total > 0L) written.toFloat() / total.toFloat() else null)
                    read = source.read(buffer)
                }
            }
        }
        return promote(partial, onProgress)
    }

    private fun promote(partial: File, onProgress: (Float?) -> Unit): DownloadOutcome {
        val target = File(partial.parentFile, partial.name.removeSuffix(PARTIAL_SUFFIX))
        return if (partial.renameTo(target)) {
            onProgress(1f)
            DownloadOutcome.Completed
        } else {
            DownloadOutcome.Failed("No se pudo guardar el modelo descargado")
        }
    }

    private fun File.lengthIfPresent(): Long = if (isFile) length() else 0L
}
