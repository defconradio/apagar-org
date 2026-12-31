package org.apagar.androidApp

import android.content.Context
import android.content.ContextWrapper
import android.os.Bundle
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.runBlocking
import org.apagar.shared.data.service.AndroidFileEngine
import org.apagar.shared.domain.model.GemmaModelConfig
import org.apagar.shared.domain.model.LocalModelCatalogue
import org.apagar.shared.domain.service.GenerationChunk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNotNull
import org.junit.Test

/** Opt-in comparison through the production engine, never the user's settings or conversations. */
class ThinkingDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = object : ContextWrapper(instrumentation.targetContext) {
        override fun getSharedPreferences(name: String, mode: Int) =
            super.getSharedPreferences("test_thinking_$name", Context.MODE_PRIVATE)
    }

    @Test
    fun compareInstalledModel() {
        val id = InstrumentationRegistry.getArguments().getString("thinkingModel")
        assumeNotNull(id)
        val model = checkNotNull(LocalModelCatalogue.byId(checkNotNull(id)))
        check(File(context.filesDir, model.fileName).isFile) { "Install the selected model first" }
        val config = GemmaModelConfig(modelId = model.id)
        val engine = AndroidFileEngine(context, config)
        runBlocking {
            try {
                check(engine.modelMenu().thinking != null)
                assertFalse(engine.thinkingControl.setThinking(LocalModelCatalogue.GEMMA_3_270M.id, true))
                assertTrue(engine.warmUp())
                for (enabled in listOf(false, true)) {
                    assertTrue(engine.thinkingControl.setThinking(model.id, enabled))
                    assertEquals(enabled, engine.modelMenu().thinking)
                    val reopened = AndroidFileEngine(context, config)
                    assertEquals(enabled, reopened.modelMenu().thinking)
                    reopened.releaseForSwitch()
                    engine.measure(enabled)
                }
            } finally {
                engine.releaseForSwitch()
            }
        }
    }

    private suspend fun AndroidFileEngine.measure(enabled: Boolean) {
        val prompt = "Un libro cuesta 80 euros. Tiene un descuento del 25 %. ¿Cuánto pagas? Responde en una frase."
        val start = SystemClock.elapsedRealtime()
        var first: Long? = null
        var answer = ""
        generateStreamWithUsage(prompt, 512).collect { chunk ->
            when (chunk) {
                is GenerationChunk.Failure -> error(chunk.message)
                is GenerationChunk.Text -> {
                    if (first == null && chunk.text.isNotBlank()) first = SystemClock.elapsedRealtime() - start
                    answer = chunk.text
                }
                is GenerationChunk.Usage -> Unit
            }
        }
        assertTrue("Empty answer", answer.isNotBlank())
        assertFalse("Non-display channel in answer", Regex("</?think>|<\\|channel>|<channel\\|>").containsMatchIn(answer))
        instrumentation.sendStatus(2, Bundle().apply {
            putString("sample", "thinking=$enabled firstMs=$first totalMs=${SystemClock.elapsedRealtime() - start} " +
                "chars=${answer.length} correctPrice=${Regex("\\b60\\b").containsMatchIn(answer)}")
        })
    }
}
