package org.apagar.shared.data.service

import com.google.ai.edge.litertlm.LiteRtLmJniException
import com.google.ai.edge.litertlm.Role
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
import org.apagar.shared.domain.service.ChatExchange
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class LiteRtRuntimeGuardsTest {

    @Test
    fun priorAnswersUseNativeModelRolesRatherThanUserTranscriptText() {
        val config = conversationConfig(listOf(ChatExchange("first", "answer"), ChatExchange("second", "reply")))
        assertEquals(listOf(Role.USER, Role.MODEL, Role.USER, Role.MODEL), config.initialMessages.map { it.role })
        assertEquals(listOf("first", "answer", "second", "reply"), config.initialMessages.map { it.textOrEmpty() })
    }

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
    fun onlyThinkingExportsHaveABoundedReasoningMode() {
        assertNull(LiteRtThinking.forModel(LocalModelCatalogue.GEMMA_3_270M))
        val qwen = checkNotNull(LiteRtThinking.forModel(LocalModelCatalogue.QWEN3_0_6B))
        assertEquals(true, qwen.defaultEnabled)
        assertEquals(false, qwen.config(false).enableThinking)
        assertEquals(256, qwen.config(true).thinkingTokenBudget)
        val largerQwen = checkNotNull(LiteRtThinking.forModel(LocalModelCatalogue.QWEN3_1_7B))
        assertEquals(false, largerQwen.defaultEnabled)
        assertEquals(256, largerQwen.config(true).thinkingTokenBudget)
        for (option in listOf(LocalModelCatalogue.MEDGEMMA_2_E4B, LocalModelCatalogue.GEMMA_4_E2B)) {
            val mode = checkNotNull(LiteRtThinking.forModel(option))
            assertEquals(false, mode.defaultEnabled)
            assertEquals(true, mode.config(true).enableThinking)
            assertEquals(64, mode.config(true).thinkingTokenBudget)
        }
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
