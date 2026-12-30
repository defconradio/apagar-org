package org.apagar.shared.data.service

import com.google.ai.edge.litertlm.LiteRtLmJniException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.apagar.shared.domain.model.LocalModelCatalogue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class LiteRtRuntimeGuardsTest {

    @Test
    fun aJniFailureCleansUpSoTheNextBackendCanRetry() {
        var cleaned = 0
        // A GPU graph the runtime cannot delegate arrives as a JNI exception, not
        // IllegalStateException — the crash this regression covers.
        val gpu: Int? = tryConversation(onFailure = { cleaned++ }) {
            throw LiteRtLmJniException("gpu graph was not fully delegated")
        }

        assertNull(gpu)
        assertEquals(1, cleaned)

        val cpu = tryConversation(onFailure = { cleaned++ }) { 7 }

        assertEquals(7, cpu)
        assertEquals(1, cleaned)
    }

    @Test
    fun anIllegalStateStillCleansUp() {
        var cleaned = 0
        val result: Int? = tryConversation(onFailure = { cleaned++ }) {
            throw IllegalStateException("corrupt model")
        }

        assertNull(result)
        assertEquals(1, cleaned)
    }

    @Test
    fun cancellationIsNotSwallowed() {
        var cleaned = 0
        assertFailsWith<CancellationException> {
            tryConversation(onFailure = { cleaned++ }) {
                throw CancellationException("scope cancelled")
            }
        }
        assertEquals(0, cleaned)
    }

    @Test
    fun qwenAndMedGemmaRequestDirectAnswers() {
        assertEquals(
            mapOf("enable_thinking" to false),
            promptExtras(LocalModelCatalogue.QWEN3_0_6B),
        )
        assertEquals(false, promptExtras(LocalModelCatalogue.MEDGEMMA_2_E4B)["enable_thinking"])
        assertEquals(emptyMap(), promptExtras(LocalModelCatalogue.GEMMA_4_E2B))
        assertEquals(emptyMap(), promptExtras(LocalModelCatalogue.GEMMA_3_270M))
    }

    @Test
    fun stoppingCancelsNativeWorkBeforeTheMutexReleases() = runTest {
        val events = mutableListOf<String>()
        val collected = CompletableDeferred<Unit>()
        val job = launch {
            try {
                flow {
                    emit(1)
                    collected.complete(Unit)
                    awaitCancellation()
                }.cancelNativeOnStop { events.add("cancel") }.collect { }
            } finally {
                events.add("released")
            }
        }
        collected.await()
        job.cancelAndJoin()

        assertEquals(listOf("cancel", "released"), events)
    }

    @Test
    fun normalCompletionDoesNotCancelNativeWork() = runTest {
        val values = flowOf(1).cancelNativeOnStop { error("unexpected") }.toList()

        assertEquals(listOf(1), values)
    }

    @Test
    fun unrelatedRuntimeExceptionsPropagate() {
        assertFailsWith<IllegalArgumentException> {
            tryConversation(onFailure = { }) { throw IllegalArgumentException("a bug, not a model") }
        }
    }
}
