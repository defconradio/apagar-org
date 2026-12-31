package org.apagar.androidApp

import android.os.Bundle
import android.os.Debug
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.ExperimentalApi
import com.google.ai.edge.litertlm.ExperimentalFlags
import java.io.File
import kotlinx.coroutines.runBlocking
import org.apagar.shared.domain.model.LocalModelCatalogue
import org.json.JSONObject
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Opt-in benchmark. No downloads, changes to model selection or access to user conversations. */
@OptIn(ExperimentalApi::class)
class LocalInferenceBenchmarkTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val mode = InstrumentationRegistry.getArguments().getString("benchmark")
    private val extras = if (mode == "cpu") emptyMap() else mapOf("enable_thinking" to false)

    @Test
    fun benchmarkLocalModel() {
        val model = when (mode) {
            "cpu" -> LocalModelCatalogue.GEMMA_3_270M
            "qwen-cpu", "qwen-gpu" -> LocalModelCatalogue.QWEN3_0_6B
            "med-gpu" -> LocalModelCatalogue.MEDGEMMA_2_E4B
            else -> return assumeTrue("Specify a benchmark mode", false)
        }
        val file = if (model == LocalModelCatalogue.QWEN3_0_6B) {
            File(context.cacheDir, "qwen-benchmark-8d42ab5f.litertlm")
        } else File(context.filesDir, model.fileName)
        check(file.length() == model.sizeBytes) { "Missing benchmark file for $mode" }
        val config = EngineConfig(
            modelPath = file.absolutePath,
            backend = if (mode == "cpu" || mode == "qwen-cpu") Backend.CPU() else Backend.GPU(),
            cacheDir = context.cacheDir.absolutePath,
        )
        val previous = ExperimentalFlags.enableBenchmark
        val engine = Engine(config)
        try {
            ExperimentalFlags.enableBenchmark = true
            val baseline = Debug.getPss()
            val start = SystemClock.elapsedRealtime()
            engine.initialize()
            engine.createConversation().use {
                report(JSONObject().put("loadMs", SystemClock.elapsedRealtime() - start).put("baseKiB", baseline))
            }
            runBlocking {
                engine.measure("warmup", "Hola", 4)
                repeat(3) { engine.measure("short", "Explica la inflación en cinco frases con un ejemplo sencillo.", 32) }
                engine.measure("discount", "Un libro cuesta 80 euros. Tiene un descuento del 25 %. " +
                    "¿Cuánto pagas? Responde en español en una frase.", 32)
                engine.measure("summary", "Resume en español en una sola frase: La biblioteca cerrará el lunes " +
                    "por obras y volverá a abrir el martes a las nueve.", 32)
                val question = "Explica en detalle qué es la inflación, cómo afecta al ahorro y al poder " +
                    "adquisitivo. Incluye ejemplos de cada efecto en una familia. Escribe al menos 200 palabras."
                val history = "User: ¿Qué es el ahorro?\nAssistant: " +
                    "El ahorro familiar permite afrontar gastos imprevistos, comprar una casa y preparar la jubilación. ".repeat(23) +
                    "\nUser: ¿Qué es un presupuesto?\nAssistant: " +
                    "Un presupuesto mensual compara ingresos y gastos, y permite tomar decisiones antes de comprar. ".repeat(23) +
                    "\nUser: "
                engine.measure("long", question, 128)
                engine.measure("history", history + question, 128)
            }
        } finally {
            ExperimentalFlags.enableBenchmark = previous
            engine.close()
        }
    }

    private suspend fun Engine.measure(name: String, prompt: String, limit: Int) = createConversation().use { conversation ->
        val start = SystemClock.elapsedRealtime()
        var first: Long? = null
        val answer = StringBuilder()
        conversation.sendMessageStream(prompt, extraContext = extras, maxOutputToken = limit).collect { message ->
            val text = message.contents.contents.filterIsInstance<Content.Text>().joinToString("") { it.text }
            if (text.isNotEmpty() && first == null) first = SystemClock.elapsedRealtime() - start
            answer.append(text)
        }
        val elapsed = SystemClock.elapsedRealtime() - start
        val info = conversation.getBenchmarkInfo()
        check(answer.isNotBlank() && info.lastDecodeTokenCount > 0)
        val row = JSONObject().put("name", name).put("firstMs", first).put("elapsedMs", elapsed)
            .put("input", info.lastPrefillTokenCount).put("output", info.lastDecodeTokenCount)
            .put("tokSec", info.lastDecodeTokensPerSecond).put("pssKiB", Debug.getPss())
        if (name == "discount" || name == "summary") row.put("answer", answer.toString())
        report(row)
    }

    private fun report(row: JSONObject) {
        instrumentation.sendStatus(2, Bundle().apply { putString("sample", row.put("mode", mode).toString()) })
    }
}
