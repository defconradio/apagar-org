package org.apagar.shared.data.service

import java.io.ByteArrayOutputStream
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import org.apagar.shared.domain.service.ChatTurn
import org.apagar.shared.domain.service.GenerationChunk

internal object LlamaNative {
    val available by lazy {
        try {
            System.loadLibrary("apagar_llama")
            true
        } catch (_: UnsatisfiedLinkError) {
            false
        }
    }

    external fun open(path: String, threads: Int): Long
    external fun close(handle: Long)
    external fun start(handle: Long, parts: Array<ByteArray>): Int
    external fun prefill(handle: Long): Int
    external fun next(handle: Long): ByteArray?
}

/** Text-only templates for the pinned GGUF families. Keep content separate from control tokens. */
internal enum class LlamaTemplate(private val user: String, private val assistant: String, private val end: String) {
    GEMMA3("<start_of_turn>user\n", "<start_of_turn>model\n", "<end_of_turn>\n"),
    GEMMA4("<|turn>user\n", "<|turn>model\n", "<turn|>\n"),
    QWEN3("<|im_start|>user\n", "<|im_start|>assistant\n", "<|im_end|>\n");

    fun parts(turn: ChatTurn): Array<ByteArray> = buildList {
        add(user.encodeToByteArray())
        for (exchange in turn.history) {
            add(exchange.question.encodeToByteArray())
            add((end + assistant).encodeToByteArray())
            add(exchange.answer.encodeToByteArray())
            add((end + user).encodeToByteArray())
        }
        add(turn.currentPrompt.encodeToByteArray())
        val prefix = if (this@LlamaTemplate == QWEN3) "<think>\n\n</think>\n\n" else ""
        add((end + assistant + prefix).encodeToByteArray())
    }.toTypedArray()

    companion object {
        fun forId(id: String): LlamaTemplate = when {
            id.startsWith("gemma-3-") -> GEMMA3
            id.startsWith("gemma-4-") -> GEMMA4
            id.startsWith("qwen3-") -> QWEN3
            else -> error("Unknown GGUF chat template")
        }
    }
}

/** Called only under the file engine's runtime mutex, including cancellation and release. */
internal class LlamaRuntime {
    private var handle = 0L
    private var loaded: Pair<String, Int>? = null

    fun open(path: String, threads: Int): Boolean {
        val target = path to threads
        if (loaded != target) {
            close()
            handle = LlamaNative.open(path, threads)
            if (handle != 0L) loaded = target
        }
        return handle != 0L
    }

    fun close() {
        if (handle != 0L) LlamaNative.close(handle)
        handle = 0L
        loaded = null
    }

    fun generate(turn: ChatTurn, id: String): Flow<GenerationChunk> = flow {
        val input = LlamaNative.start(handle, LlamaTemplate.forId(id).parts(turn))
        if (input < 0) {
            emit(GenerationChunk.Failure("El mensaje supera el contexto del modelo. Acorta el texto."))
        } else if (input == 0 || !prefill(input)) {
            emit(GenerationChunk.Failure(INFERENCE_ERROR))
        } else {
            val bytes = ByteArrayOutputStream()
            var tokens = 0
            while (tokens < OUTPUT_LIMIT) {
                currentCoroutineContext().ensureActive()
                val piece = LlamaNative.next(handle) ?: return@flow emit(GenerationChunk.Failure(INFERENCE_ERROR))
                if (piece.isEmpty()) break
                tokens++
                bytes.write(piece)
                val text = bytes.toString("UTF-8")
                if (!text.endsWith('\uFFFD')) emit(GenerationChunk.Text(text, tokens))
            }
            emit(GenerationChunk.Usage(tokens, input))
        }
    }

    private suspend fun prefill(input: Int): Boolean {
        var processed = 0
        while (processed < input) {
            currentCoroutineContext().ensureActive()
            processed = LlamaNative.prefill(handle)
            if (processed < 0) return false
        }
        return true
    }

    private companion object {
        const val OUTPUT_LIMIT = 512
        const val INFERENCE_ERROR = "No se pudo generar la respuesta con llama.cpp."
    }
}
