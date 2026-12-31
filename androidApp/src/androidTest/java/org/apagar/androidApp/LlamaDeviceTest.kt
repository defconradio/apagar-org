package org.apagar.androidApp

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.apagar.shared.data.repository.InMemoryLocalModelSelectionRepository
import org.apagar.shared.data.service.AndroidFileEngine
import org.apagar.shared.domain.model.BackendPreference
import org.apagar.shared.domain.model.EngineAvailability
import org.apagar.shared.domain.model.InferenceBackend
import org.apagar.shared.domain.service.ChatExchange
import org.apagar.shared.domain.service.ChatTurn
import org.apagar.shared.domain.service.GenerationChunk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Opt-in. Uses only installed weights and restores the previous per-model preference. */
class LlamaDeviceTest {
    @Test
    fun cancelAndAskAgain() {
        val id = InstrumentationRegistry.getArguments().getString("gguf")
        assumeTrue("Specify -e gguf <model-id>", id != null)
        val model = checkNotNull(id)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val preferences = context.getSharedPreferences("local_ai", Context.MODE_PRIVATE)
        val key = "runtime.$model"
        val saved = preferences.getString(key, null)
        val engine = AndroidFileEngine(context, selectionRepository = InMemoryLocalModelSelectionRepository())
        runBlocking {
            try {
                withTimeout(120_000) {
                    val row = engine.modelMenu().choices.single { it.id == model }
                    if (row.backends != null) assertTrue(engine.backendControl.select(model, BackendPreference.CPU))
                    assertTrue(engine.selectModel(model))
                    val support = engine.support()
                    assertEquals(InferenceBackend.LLAMA_CPU, support.backend)
                    assertEquals(EngineAvailability.AVAILABLE, support.availability)
                    assertTrue(engine.warmUp())
                    val first = engine.generateStream("Explain the history of trains.", 4000).first()
                    assertTrue(first.isNotBlank())
                    val turn = ChatTurn(
                        "What is the capital of France? Answer with one word.",
                        listOf(ChatExchange("What is two plus two?", "Four.")),
                    )
                    val result = engine.generateTurn(turn).toList()
                    val answer = result.filterIsInstance<GenerationChunk.Text>().last().text
                    assertTrue(answer.contains("Paris", ignoreCase = true))
                    val usage = result.last() as GenerationChunk.Usage
                    assertTrue(checkNotNull(usage.promptTokens) > 0 && checkNotNull(usage.outputTokens) > 0)
                    if (row.backends != null) {
                        assertTrue(engine.backendControl.select(model, BackendPreference.LITERT))
                        assertEquals(InferenceBackend.GEMMA_LITERT, engine.support().backend)
                    }
                }
            } finally {
                engine.releaseForSwitch()
                preferences.edit().putString(key, saved).apply()
            }
        }
    }
}
