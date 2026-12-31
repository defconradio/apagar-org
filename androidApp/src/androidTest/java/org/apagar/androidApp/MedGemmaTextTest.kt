package org.apagar.androidApp

import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.runBlocking
import org.apagar.shared.data.service.AndroidFileEngine
import org.apagar.shared.domain.model.GemmaModelConfig
import org.apagar.shared.domain.model.LocalModelCatalogue
import org.apagar.shared.domain.service.GenerationChunk
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Exercise the same text stream as ordinary chat without downloading a model. */
class MedGemmaTextTest {
    @Test
    fun answersATextQuestionWithTheInstalledModel() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val model = LocalModelCatalogue.MEDGEMMA_2_E4B
        assumeTrue(File(context.filesDir, model.fileName).length() == model.sizeBytes)
        val engine = AndroidFileEngine(context, GemmaModelConfig(modelId = model.id))
        runBlocking {
            try {
                val reply = engine.generateStreamWithUsage("What is the capital of France? Answer in one word.", 64)
                    .filterIsInstance<GenerationChunk.Text>().last().text
                assertTrue("Unexpected reply: ${reply.take(100)}", reply.contains("Paris", ignoreCase = true))
            } finally {
                engine.releaseForSwitch()
            }
        }
    }
}
