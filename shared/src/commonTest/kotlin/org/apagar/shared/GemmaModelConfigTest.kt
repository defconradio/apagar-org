package org.apagar.shared

import org.apagar.shared.domain.model.GemmaModelConfig
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GemmaModelConfigTest {

    @Test
    fun aBlankUrlMeansTheFallbackCannotBeProvisioned() {
        assertFalse(GemmaModelConfig(modelUrl = "").isConfigured)
    }

    @Test
    fun aConfiguredUrlMeansTheFallbackCanBeProvisioned() {
        assertTrue(GemmaModelConfig(modelUrl = "https://example.org/model.litertlm").isConfigured)
    }
}
