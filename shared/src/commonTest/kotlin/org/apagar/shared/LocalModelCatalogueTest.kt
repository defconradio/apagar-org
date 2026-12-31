package org.apagar.shared

import org.apagar.shared.domain.model.CommunityEdition
import org.apagar.shared.domain.model.LocalModelCatalogue
import org.apagar.shared.domain.model.LocalModelChooser
import org.apagar.shared.domain.model.LocalModelMenu
import org.apagar.shared.domain.model.families
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LocalModelCatalogueTest {
    @Test
    fun installedCommunityModelsNeverBecomeAutomaticSelections() {
        val ids = CommunityEdition.entries.map { it.id }
        assertNull(LocalModelChooser.defaultModel(ids, { it }) { true })
        val standard = LocalModelCatalogue.GEMMA_3_270M.id
        assertEquals(standard, LocalModelChooser.defaultModel(ids + standard, { it }) { it in ids })
    }

    @Test
    fun communityGemmaHasItsOwnVerifiedDownloadAndSharesTheStandardRow() {
        val standard = LocalModelCatalogue.GEMMA_4_E2B
        val variant = LocalModelCatalogue.GEMMA_4_COMMUNITY
        assertFalse(variant in LocalModelCatalogue.general)
        assertTrue(variant.downloadUrl.endsWith("/${variant.fileName}"))
        assertTrue(Regex("[0-9a-f]{64}").matches(assertNotNull(variant.sha256)))
        val menu = LocalModelMenu(choices = LocalModelChooser.choices(16L * 1024 * 1024 * 1024))
        val families = menu.families()
        assertFalse(families.any { it.standard.id == variant.id })
        val gemma = families.single { it.standard.id == standard.id }
        assertEquals(variant.id, gemma.current(variant.id).id)
        assertEquals(standard.id, gemma.current(null).id)
        assertEquals(standard.id, gemma.current(standard.id).id)
        assertEquals(standard.minTotalMemoryBytes, variant.minTotalMemoryBytes)
    }

    @Test
    fun freshInstallStartsOnGemma270mButDoesNotReplaceInstalledModels() {
        val all = LocalModelCatalogue.all
        val small = LocalModelCatalogue.GEMMA_3_270M
        val larger = LocalModelCatalogue.GEMMA_4_E2B
        val medical = LocalModelCatalogue.MEDGEMMA_2_E4B
        assertEquals(small, LocalModelChooser.defaultModel(all, { it.id }) { false })
        assertEquals(larger, LocalModelChooser.defaultModel(all, { it.id }) { it == larger })
        assertEquals(small, LocalModelChooser.defaultModel(all, { it.id }) { it == medical })
        assertEquals(larger, LocalModelChooser.defaultModel(listOf(larger), { it.id }) { false })
    }

    @Test
    fun medGemmaIsOptInAndUsesInstalledRamWithoutChangingOtherModelGates() {
        val medical = LocalModelCatalogue.MEDGEMMA_2_E4B
        assertFalse(medical in LocalModelCatalogue.general)
        assertEquals(medical, LocalModelCatalogue.byId("medgemma-2-e4b"))
        val eightGiB = 8L * 1024 * 1024 * 1024
        assertFalse(LocalModelChooser.fits(medical, eightGiB))
        val installed = 12L * 1024 * 1024 * 1024
        val choices = LocalModelChooser.choices(eightGiB, installed)
        assertTrue(choices.single { it.id == medical.id }.enabled)
        assertFalse(choices.single { it.id == LocalModelCatalogue.GEMMA_4_E2B.id }.enabled)
    }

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
    fun largerQwenIsAnIndependentVerifiedOptionNotAReplacement() {
        val larger = assertNotNull(LocalModelCatalogue.byId("qwen3-1.7b"))
        val smaller = LocalModelCatalogue.QWEN3_0_6B
        assertTrue(larger.downloadUrl.endsWith("/${larger.fileName}"))
        assertTrue(Regex("[0-9a-f]{64}").matches(assertNotNull(larger.sha256)))
        val fourGiB = LocalModelChooser.choices(4L * 1024 * 1024 * 1024)
        assertTrue(fourGiB.single { it.id == smaller.id }.enabled)
        assertFalse(fourGiB.single { it.id == larger.id }.enabled)
        val enabled = LocalModelChooser.choices(8L * 1024 * 1024 * 1024).filter { it.enabled }
        assertTrue(enabled.any { it.id == larger.id && it.isAppOwned })
        assertTrue(enabled.any { it.id == smaller.id && it.isAppOwned })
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
