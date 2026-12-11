package org.apagar.shared

import org.apagar.shared.data.service.StreamingTextAccumulator
import kotlin.test.Test
import kotlin.test.assertEquals

class StreamingTextAccumulatorTest {

    @Test
    fun accumulatesDeltaChunks() {
        val accumulator = StreamingTextAccumulator()

        assertEquals("Hola", accumulator.append("Hola"))
        assertEquals("Hola mundo", accumulator.append(" mundo"))
        assertEquals("Hola mundo", accumulator.text())
    }

    @Test
    fun treatsChunkExtendingSeenTextAsCumulativeSnapshot() {
        val accumulator = StreamingTextAccumulator()

        accumulator.append("Hola")

        // Some runtime versions re-emit the full text so far instead of a delta.
        assertEquals("Hola mundo", accumulator.append("Hola mundo"))
    }

    @Test
    fun ignoresEmptyChunks() {
        val accumulator = StreamingTextAccumulator()

        accumulator.append("Hola")

        assertEquals("Hola", accumulator.append(""))
        assertEquals("Hola", accumulator.text())
    }

    @Test
    fun startsFromFirstChunkWhenEmpty() {
        assertEquals("Hola", StreamingTextAccumulator().append("Hola"))
    }
}
