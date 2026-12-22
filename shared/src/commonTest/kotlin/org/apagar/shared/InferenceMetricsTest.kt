package org.apagar.shared

import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.nanoseconds
import org.apagar.shared.domain.model.InferenceMetrics
import org.apagar.shared.domain.model.TokenHeuristic
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class InferenceMetricsTest {

    @Test
    fun computesTokensPerSecondFromReportedTokensAndDuration() {
        val metrics = InferenceMetrics(outputTokens = 100, duration = 2_000.milliseconds)

        // 100 tokens in 2 seconds is 50 tokens per second.
        assertEquals(50f, metrics.tokensPerSecond)
    }

    @Test
    fun throughputIsNullWhenThePlatformReportsNoTokenCount() {
        val metrics = InferenceMetrics(outputTokens = null, duration = 2_000.milliseconds)

        assertNull(metrics.tokensPerSecond)
    }

    @Test
    fun throughputIsNullForAZeroDurationSoTheUiNeverShowsInfinity() {
        val metrics = InferenceMetrics(outputTokens = 100, duration = 0.milliseconds)

        assertNull(metrics.tokensPerSecond)
    }

    @Test
    fun describesThroughputAndTokenCount() {
        val metrics = InferenceMetrics(outputTokens = 124, duration = 6_700.milliseconds)

        assertEquals("18.5 tok/s · 124 tokens", metrics.describe())
    }

    @Test
    fun marksEstimatedFiguresSoTheyAreNotReadAsExact() {
        val metrics = InferenceMetrics(
            outputTokens = 124,
            duration = 6_700.milliseconds,
            tokensAreEstimated = true,
        )

        assertTrue(metrics.describe().startsWith("≈"), metrics.describe())
    }

    @Test
    fun heuristicEstimatesFourCharactersPerToken() {
        assertEquals(1, TokenHeuristic.estimate("Hola"))
        assertEquals(3, TokenHeuristic.estimate("Hola mundo"))
        // Rounds up rather than truncating, so the budget gate never under-counts.
        assertEquals(1, TokenHeuristic.estimate("abc"))
    }

    @Test
    fun aZeroTokenCountIsNotTreatedAsARealMeasurement() {
        // ML Kit reports zero when it has no accounting for a chunk; the estimate stands in so the
        // UI never shows "0 tok/s" as if it were a measured figure.
        val metrics = InferenceMetrics(outputTokens = 0, duration = 1_000.milliseconds)

        assertNull(metrics.tokensPerSecond)
        assertEquals("1000 ms", metrics.describe())
    }

    @Test
    fun subMillisecondGenerationsStillReportThroughput() {
        // A generation that finishes in under a millisecond would be zero after truncation to
        // whole milliseconds, which would hide the throughput entirely.
        val metrics = InferenceMetrics(outputTokens = 10, duration = 500.nanoseconds)

        // 10 tokens in 500ns is 20 million tokens per second.
        assertEquals(20_000_000f, metrics.tokensPerSecond)
    }
}
