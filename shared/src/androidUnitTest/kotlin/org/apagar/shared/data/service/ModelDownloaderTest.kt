package org.apagar.shared.data.service

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.security.MessageDigest
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlinx.coroutines.test.runTest
import org.apagar.shared.domain.model.DownloadOutcome
import org.apagar.shared.domain.model.LocalModelCatalogue

class ModelDownloaderTest {
    @Test
    fun interruptedDownloadResumesAndChecksTheEntireFileBeforeInstallation() = runTest {
        val bytes = "model data".encodeToByteArray()
        val model = LocalModelCatalogue.MEDGEMMA_2_E4B.copy(
            sizeBytes = bytes.size.toLong(),
            sha256 = MessageDigest.getInstance("SHA-256").digest(bytes).toHexString(),
        )
        val directory = createTempDirectory().toFile()
        val target = directory.resolve(model.fileName)
        val partial = directory.resolve("${model.fileName}.part")
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val url = "http://127.0.0.1:${server.address.port}/weights"
        server.createContext("/weights") { exchange ->
            val resume = exchange.requestHeaders.getFirst("Range") == "bytes=5-"
            val body = if (resume) bytes.drop(5).toByteArray() else bytes.take(5).toByteArray()
            if (resume) exchange.responseHeaders.add("Content-Range", "bytes 5-9/10")
            exchange.sendResponseHeaders(if (resume) 206 else 200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        try {
            assertIs<DownloadOutcome.Failed>(ModelDownloader.download(url, target, model) {})
            assertFalse(target.exists())
            assertEquals("model", partial.readText())
            val progress = mutableListOf<Float?>()
            assertEquals(DownloadOutcome.Completed, ModelDownloader.download(url, target, model) { progress.add(it) })
            assertEquals("model data", target.readText())
            assertEquals(1f, progress.last())
            assertFalse(partial.exists())

            partial.writeText("wrong")
            assertIs<DownloadOutcome.Failed>(ModelDownloader.download(url, target, model) {})
            assertFalse(partial.exists())
            assertEquals("model data", target.readText())
        } finally {
            server.stop(0)
            target.delete()
            partial.delete()
            directory.delete()
        }
    }
}
