package org.apagar.shared.data.service

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.security.MessageDigest
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import org.apagar.shared.domain.model.DownloadOutcome
import org.apagar.shared.domain.model.LocalModelCatalogue

class AndroidModelDownloadsTest {
    @Test
    fun skipsInstalledFilesResumesAndRechecksSpaceBeforeEachTransfer() = runTest {
        val directory = createTempDirectory().toFile()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val requests = mutableListOf<String>()
        val bytes = "localmodel".encodeToByteArray()
        val pin = MessageDigest.getInstance("SHA-256").digest(bytes).toHexString()
        val stores = listOf(LocalModelCatalogue.GEMMA_4_E2B, LocalModelCatalogue.MEDGEMMA_2_E4B,
            LocalModelCatalogue.GEMMA_4_COMMUNITY).map { model ->
            LocalModelStore(
                directory, model.copy(sizeBytes = bytes.size.toLong(), sha256 = pin),
                "http://127.0.0.1:${server.address.port}/${model.id}",
            )
        }
        val (installed, medical, community) = stores
        installed.file.writeBytes(bytes)
        directory.resolve("${community.file.name}.part").writeText("local")
        var free = 14L
        val installer = AndroidModelDownloads({ stores + community }, { free })
        server.createContext("/") { exchange ->
            requests.add(exchange.requestURI.path)
            val resume = exchange.requestHeaders.getFirst("Range") == "bytes=5-"
            val body = if (resume) bytes.copyOfRange(5, 10) else bytes
            if (resume) exchange.responseHeaders.add("Content-Range", "bytes 5-9/10")
            exchange.sendResponseHeaders(if (resume) 206 else 200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        try {
            val preview = installer.preview()
            assertEquals(2, preview.count)
            assertEquals(15L, preview.remainingBytes)
            assertTrue(preview.includesCommunity && preview.includesMedGemma)
            assertFalse(preview.fits)
            assertIs<DownloadOutcome.Failed>(installer.downloadAll(preview) {})
            assertTrue(requests.isEmpty())

            free = 15
            val outcome = installer.downloadAll(installer.preview()) { if (it.percent == 100) free = 9 }
            assertIs<DownloadOutcome.Failed>(outcome)
            assertTrue(community.isDownloaded())
            assertFalse(medical.isDownloaded())
            assertEquals(listOf("/${community.option.id}"), requests)

            free = 10
            assertEquals(DownloadOutcome.Completed, installer.downloadAll(installer.preview()) {})
            assertEquals(listOf("/${community.option.id}", "/${medical.option.id}"), requests)
            assertEquals(0, installer.preview().count)
            assertTrue(stores.all { it.file.readBytes().contentEquals(bytes) })
        } finally {
            server.stop(0)
            directory.deleteRecursively()
        }
    }
}
