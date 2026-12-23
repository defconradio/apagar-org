package org.apagar.shared.data.service

import android.content.Context
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import io.github.aakira.napier.Napier

/**
 * Owns the loaded LiteRT-LM runtime: the engine, the conversation and the backend choice.
 *
 * The runtime is created on demand and kept alive for the session, because loading a
 * multi-gigabyte model takes many seconds. It is released explicitly, because a mapped model file
 * cannot be deleted on some platforms while it is still open.
 */
class LiteRtRuntime(private val context: Context) {

    private var engine: Engine? = null
    private var conversation: Conversation? = null

    private var loadedPath: String? = null

    @Volatile
    private var resetRequested = false

    // Reset lazily on the next turn, off the UI thread and after cancellation of the old turn.
    fun resetConversation() {
        resetRequested = true
    }

    /**
     * Loads the model at [modelPath] and opens a conversation on it.
     *
     * The GPU backend is preferred and the CPU is the fallback: some devices advertise a GPU the
     * runtime cannot use, which surfaces as a failure when the engine is initialized. The CPU
     * backend works everywhere, just slower.
     *
     * Returns null when neither backend can be initialized, for example because the model file is
     * missing, corrupt or half-downloaded.
     */
    fun open(modelPath: String): Conversation? {
        if (loadedPath != modelPath) close()
        if (resetRequested) {
            resetRequested = false
            runCatching { conversation?.close() }
            conversation = null
        }
        return conversation ?: restartConversation() ?: loadModel(modelPath)
    }

    private fun restartConversation(): Conversation? =
        engine?.let { loaded ->
            try {
                loaded.createConversation().also { conversation = it }
            } catch (e: IllegalStateException) {
                Napier.w("No se pudo reiniciar la conversación local", e)
                close()
                null
            }
        }

    private fun loadModel(modelPath: String): Conversation? {
        val gpu = create(Backend.GPU(), modelPath)
        return if (gpu != null) {
            Napier.i("El modelo local se ejecuta con el backend GPU")
            gpu
        } else {
            Napier.w("El backend GPU no está disponible; se usará la CPU")
            create(Backend.CPU(), modelPath)
        }
    }

    /** Releases the runtime. Safe to call when nothing is loaded. */
    fun close() {
        runCatching { conversation?.close() }
        runCatching { engine?.close() }
        conversation = null
        engine = null
        loadedPath = null
    }

    private fun create(backend: Backend, modelPath: String): Conversation? = try {
        val config = EngineConfig(
            modelPath = modelPath,
            backend = backend,
            cacheDir = context.cacheDir.absolutePath,
        )
        val created = Engine(config)
        engine = created
        created.initialize()
        loadedPath = modelPath
        created.createConversation().also { conversation = it }
    } catch (e: IllegalStateException) {
        close()
        // LiteRT-LM signals a missing, corrupt or half-downloaded model by throwing when the engine
        // is created or initialized. Catching it keeps the app alive: the caller sees an empty
        // stream and reports the failure instead of the app crashing.
        Napier.w("No se pudo inicializar el modelo local", e)
        null
    }
}
