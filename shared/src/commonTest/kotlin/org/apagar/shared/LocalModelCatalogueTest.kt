package org.apagar.shared

import org.apagar.shared.domain.model.LocalModelCatalogue
import org.apagar.shared.domain.model.LocalModelChooser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LocalModelCatalogueTest {

    @Test
    fun theCatalogueOffersAHighQualityAndALightOption() {
        val ids = LocalModelCatalogue.all.map { it.id }
        assertTrue(ids.contains("gemma-4-e2b"), ids.toString())
        assertTrue(ids.contains("qwen3-0.6b"), ids.toString())
    }

    @Test
    fun theLightOptionIsSmallEnoughForAnEightGigabyteDevice() {
        val light = LocalModelCatalogue.QWEN3_0_6B
        // The point of the light tier is that an 8 GB phone can run it.
        assertTrue(
            light.minTotalMemoryBytes <= 8L * 1024 * 1024 * 1024,
            "${light.minTotalMemoryBytes} should be within an 8 GB device's RAM",
        )
    }

    @Test
    fun theLightOptionIsSubstantiallySmallerThanTheQualityOne() {
        val light = LocalModelCatalogue.QWEN3_0_6B
        val quality = LocalModelCatalogue.GEMMA_4_E2B
        assertTrue(
            light.sizeBytes * 2 < quality.sizeBytes,
            "the light model should be well under half the size of the quality one",
        )
    }

    @Test
    fun aThreeGigabyteDeviceGetsOnlyTheGemma3FileOption() {
        val choices = LocalModelChooser.choices(3L * 1024 * 1024 * 1024)

        // The older models still appear, but disabled and explained — only Gemma 3 270M fits.
        assertEquals(listOf("gemma-3-270m"), choices.filter { it.enabled }.map { it.id })
        assertEquals(LocalModelCatalogue.GEMMA_3_270M, LocalModelCatalogue.byId("gemma-3-270m"))

        // Each option needs its own file: two models sharing a name would overwrite each other.
        val fileNames = LocalModelCatalogue.all.map { it.fileName }
        assertEquals(fileNames.size, fileNames.distinct().size)

        // The catalogue stays best-first: a device with plenty of RAM still sees Gemma 4 first.
        val roomy = LocalModelChooser.choices(16L * 1024 * 1024 * 1024)
        assertEquals("gemma-4-e2b", roomy.first().id)
    }

    @Test
    fun qwenUpgradeDoesNotReuseTheOldInt8File() {
        val model = LocalModelCatalogue.byId("qwen3-0.6b")
        assertNotNull(model)
        assertTrue(model.fileName != "Qwen3-0.6B.litertlm")
        assertTrue(model.downloadUrl.endsWith("/${model.fileName}"))
    }

    @Test
    fun aModelCanBeLookedUpByItsId() {
        assertEquals("gemma-4-e2b", LocalModelCatalogue.byId("gemma-4-e2b")?.id)
        assertNull(LocalModelCatalogue.byId("does-not-exist"))
    }

    @Test
    fun everyOptionPointsAtADownloadableSource() {
        for (option in LocalModelCatalogue.all) {
            assertTrue(option.downloadUrl.startsWith("https://"), option.id)
            assertNotNull(option.fileName.takeIf { it.endsWith(".litertlm") }, option.id)
            assertTrue(option.sizeBytes > 0L, option.id)
        }
    }
}
