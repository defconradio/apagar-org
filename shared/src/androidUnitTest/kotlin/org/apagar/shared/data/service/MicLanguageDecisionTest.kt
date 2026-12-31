package org.apagar.shared.data.service

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MicLanguageDecisionTest {
    @Test
    fun weakEnglishDuringTheOpeningDoesNotPreventSpanish() {
        val mic = MicLanguageDecision()
        assertFalse(mic.confirmed("en", 0.01f))
        assertFalse(mic.confirmed("en", 0.02f))
        assertFalse(mic.confirmed("es", 0.12f))
        assertTrue(mic.confirmed("es", 0.18f))
    }

    @Test
    fun aStrongGuessNeedsCorroborationAndSilenceBreaksTheSequence() {
        for (lang in listOf("en", "es")) {
            val mic = MicLanguageDecision()
            assertFalse(mic.confirmed(lang, 0.95f))
            assertFalse(mic.confirmed("", 0f))
            assertFalse(mic.confirmed(lang, 0.8f))
            assertTrue(mic.confirmed(lang, 0.9f))
        }
    }
}
