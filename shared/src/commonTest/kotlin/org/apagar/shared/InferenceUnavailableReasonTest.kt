package org.apagar.shared

import org.apagar.shared.domain.model.InferenceUnavailableExplainer
import org.apagar.shared.domain.model.InferenceUnavailableReason
import kotlin.test.Test
import kotlin.test.assertTrue

class InferenceUnavailableReasonTest {

    @Test
    fun missingRuntimeExplainsThatAiCoreIsAbsent() {
        val summary = InferenceUnavailableExplainer.explain(InferenceUnavailableReason.RUNTIME_MISSING)

        assertTrue(
            summary.contains("AICore"),
            "La explicación debe nombrar el servicio que falta: $summary",
        )
    }

    @Test
    fun unsupportedDevicePointsAtTheSupportedMatrix() {
        val summary = InferenceUnavailableExplainer.explain(
            InferenceUnavailableReason.DEVICE_UNSUPPORTED,
        )

        assertTrue(summary.contains("Gemini Nano"), summary)
        assertTrue(summary.contains("Pixel"), "Debe nombrar familias soportadas: $summary")
    }

    @Test
    fun everyReasonProducesANonEmptyExplanation() {
        InferenceUnavailableReason.entries.forEach { reason ->
            val summary = InferenceUnavailableExplainer.explain(reason)
            assertTrue(summary.isNotBlank(), "El motivo $reason necesita una explicación")
        }
    }

    @Test
    fun unknownReasonStaysGenericInsteadOfBlamingTheDevice() {
        // An unclassified failure must not accuse the hardware: the cause is genuinely unknown.
        val summary = InferenceUnavailableExplainer.explain(InferenceUnavailableReason.UNKNOWN)

        assertTrue(summary.isNotBlank(), summary)
        assertTrue(
            !summary.contains("Pixel"),
            "Un fallo no clasificado no debe afirmar que el dispositivo es incompatible: $summary",
        )
    }
}
