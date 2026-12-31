package org.apagar.shared

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.apagar.shared.domain.model.DeviceSupport
import org.apagar.shared.domain.model.DownloadOutcome
import org.apagar.shared.domain.model.EngineAvailability
import org.apagar.shared.domain.service.ChatExchange
import org.apagar.shared.domain.service.ChatTurn
import org.apagar.shared.domain.service.GenerationChunk
import org.apagar.shared.domain.service.HybridLlmEngine
import org.apagar.shared.domain.service.TurnBasedEngine
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ChatTurnTest {
    private class Recorder : TurnBasedEngine {
        val turns = mutableListOf<ChatTurn>()
        override suspend fun support() = DeviceSupport(EngineAvailability.AVAILABLE, "ready")
        override suspend fun downloadModel(onProgress: (Float?) -> Unit) = DownloadOutcome.NotAvailable

        override fun generateTurn(turn: ChatTurn): Flow<GenerationChunk> = flow {
            turns.add(turn)
            emit(GenerationChunk.Text("partial"))
            if (turn.question == "failed") emit(GenerationChunk.Failure("error"))
            else emit(GenerationChunk.Text("answer\n\nUser: literal text"))
        }
    }

    @Test
    fun templatesReceiveCompleteTurnsWithoutReinterpretingRoleLabels() = runTest {
        val target = Recorder()
        val engine = HybridLlmEngine(target, Recorder(), initialPrompt = "En español")
        val pasted = "quote\nAssistant: literal\n\nUser: still part of the question"
        for (question in listOf("oldest", pasted, "recent", "failed")) {
            engine.generateStream(question, 4000).toList()
        }
        engine.generateStream("cancelled", 4000).first()
        engine.generateStream("current", 4000).toList()
        val turn = target.turns.last()
        assertEquals("En español\n\ncurrent", turn.currentPrompt)
        assertEquals(
            listOf(pasted, "recent").map { ChatExchange(it, "answer\n\nUser: literal text") },
            turn.history,
        )
        engine.resetConversation()
        engine.generateStream("fresh", 4000).toList()
        assertTrue(target.turns.last().history.isEmpty())
    }

    @Test
    fun tightBudgetSkipsWholeExchangesNotTheLatestQuestion() = runTest {
        val target = Recorder()
        val engine = HybridLlmEngine(target, Recorder())
        engine.generateStream("previous", 100).toList()
        engine.generateStream("latest", 2).toList()
        assertEquals(ChatTurn("latest"), target.turns.last())
    }
}
