package org.apagar.shared.data.service

import io.github.aakira.napier.Napier
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.apagar.shared.domain.model.DownloadOutcome
import org.apagar.shared.domain.model.LocalModelOption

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
        option: LocalModelOption? = null,
        onProgress: (Float?) -> Unit,
    ): DownloadOutcome = try {
        val partial = partialFileFor(target)
        val pinned = option?.takeIf { it.sha256 != null }
        val existing = partial.lengthIfPresent()
        val directory = checkNotNull(partial.absoluteFile.parentFile)
        when {
            pinned != null && existing >= pinned.sizeBytes -> verifyAndPromote(partial, pinned, onProgress)
            pinned != null && directory.usableSpace < pinned.sizeBytes - existing ->
                DownloadOutcome.Failed("No hay espacio suficiente para descargar ${pinned.displayName}.")
            else -> transfer(url, partial, pinned, onProgress)
        }
    } catch (e: IOException) {
        Napier.w("La descarga del modelo falló", e)
        DownloadOutcome.Failed(e.message ?: "Falló la descarga del modelo")
    }

    private fun partialFileFor(target: File): File =
        File(target.parentFile, target.name + PARTIAL_SUFFIX)

    private suspend fun transfer(
        url: String,
        partial: File,
        pinned: LocalModelOption?,
        onProgress: (Float?) -> Unit,
    ): DownloadOutcome {
        val alreadyWritten = partial.lengthIfPresent()
        val connection = openConnection(url, alreadyWritten)
        return try {
            val code = connection.responseCode
            if (code == HTTP_OK || code == HTTP_PARTIAL) {
                writeBody(connection, partial, alreadyWritten, pinned?.sizeBytes, onProgress)
                verifyAndPromote(partial, pinned, onProgress)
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
     * Streams the response body into [partial] before verification.
     *
     * A server that ignores the `Range` header answers 200 and resends the whole body, so any bytes
     * already on disk are discarded first — appending them would produce a corrupt file.
     */
    private suspend fun writeBody(
        connection: HttpURLConnection,
        partial: File,
        alreadyWritten: Long,
        expectedSize: Long?,
        onProgress: (Float?) -> Unit,
    ) {
        val resuming = connection.responseCode == HTTP_PARTIAL && alreadyWritten > 0L
        var written = if (resuming) alreadyWritten else 0L
        val total = expectedSize ?: connection.contentLengthLong.takeIf { it > 0L }?.plus(written)
        val context = currentCoroutineContext()

        connection.inputStream.use { source ->
            FileOutputStream(partial, resuming).use { sink ->
                val buffer = ByteArray(BUFFER_SIZE)
                var read = source.read(buffer)
                while (read >= 0) {
                    context.ensureActive()
                    checkSize(written + read, expectedSize)
                    sink.write(buffer, 0, read)
                    written += read
                    onProgress(total?.let { written.toFloat() / it })
                    read = source.read(buffer)
                }
            }
        }
    }

    private fun checkSize(written: Long, expectedSize: Long?) {
        if (expectedSize != null && written > expectedSize) {
            throw IOException("La descarga supera el tamaño esperado.")
        }
    }

    private suspend fun verifyAndPromote(
        partial: File,
        pinned: LocalModelOption?,
        onProgress: (Float?) -> Unit,
    ): DownloadOutcome {
        val target = File(partial.parentFile, partial.name.removeSuffix(PARTIAL_SUFFIX))
        if (pinned != null) onProgress(null)
        return when {
            pinned != null && partial.length() < pinned.sizeBytes ->
                DownloadOutcome.Failed("Descarga incompleta. Vuelve a pulsar para reanudarla.")
            // Verify the complete file, including any bytes saved by earlier attempts.
            pinned != null && (partial.length() != pinned.sizeBytes || sha256(partial) != pinned.sha256) -> {
                partial.delete()
                DownloadOutcome.Failed("El modelo no coincide con el original. Vuelve a descargarlo.")
            }
            !partial.renameTo(target) -> DownloadOutcome.Failed("No se pudo guardar el modelo descargado")
            else -> {
                onProgress(1f)
                DownloadOutcome.Completed
            }
        }
    }

    private suspend fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val context = currentCoroutineContext()
        file.inputStream().use { input ->
            val buffer = ByteArray(BUFFER_SIZE)
            var read = input.read(buffer)
            while (read >= 0) {
                context.ensureActive()
                digest.update(buffer, 0, read)
                read = input.read(buffer)
            }
        }
        return digest.digest().toHexString()
    }

    private fun File.lengthIfPresent(): Long = if (isFile) length() else 0L
}
