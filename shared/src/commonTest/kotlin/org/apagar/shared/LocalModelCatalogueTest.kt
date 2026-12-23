package org.apagar.shared

import org.apagar.shared.domain.model.LocalModelCatalogue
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
