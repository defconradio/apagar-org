package org.apagar.shared.data.service

import android.content.Context
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.LiteRtLmJniException
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import org.apagar.shared.domain.model.LocalModelCatalogue
import org.apagar.shared.domain.model.LocalModelOption
import org.apagar.shared.domain.service.ChatExchange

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
     * Returns null if the selected backend cannot initialize the model.
     */
    fun open(modelPath: String, option: LocalModelOption, history: List<ChatExchange> = emptyList()): Conversation? {
        if (loadedPath != modelPath) close()
        if (resetRequested || history.isNotEmpty()) {
            resetRequested = false
            runCatching { conversation?.close() }
            conversation = null
        }
        val config = conversationConfig(history)
        return conversation ?: restartConversation(config) ?: loadModel(modelPath, option, config)
    }

    private fun restartConversation(config: ConversationConfig): Conversation? =
        engine?.let { loaded ->
            tryConversation(
                onFailure = { failedConversation("No se pudo reiniciar la conversación local", it) },
            ) { loaded.createConversation(config).also { conversation = it } }
        }

    private fun loadModel(modelPath: String, option: LocalModelOption, config: ConversationConfig): Conversation? {
        // Gemma 3 270M ships a generic CPU Q8 conversion: there is no GPU graph to delegate.
        if (option == LocalModelCatalogue.GEMMA_3_270M) return create(Backend.CPU(), modelPath, config)
        Napier.i("Inicializando ${option.id} con GPU sin respaldo de CPU")
        return create(Backend.GPU(), modelPath, config)?.also {
            Napier.i("El modelo local se ejecuta con el backend GPU")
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

    private fun create(backend: Backend, modelPath: String, chat: ConversationConfig): Conversation? = tryConversation(
        onFailure = { failedConversation("No se pudo inicializar el modelo local", it) },
    ) {
        val config = EngineConfig(
            modelPath = modelPath,
            backend = backend,
            cacheDir = context.cacheDir.absolutePath,
        )
        val created = Engine(config)
        engine = created
        created.initialize()
        loadedPath = modelPath
        created.createConversation(chat).also { conversation = it }
    }

    /** Releases whatever a failed attempt left behind and logs the cause for diagnostics. */
    private fun failedConversation(message: String, cause: RuntimeException) {
        close()
        Napier.w(message, cause)
    }
}

/**
 * Runs [block], treating the failures LiteRT-LM reports for an unusable model — a JNI error such as
 * a GPU graph it cannot delegate, or an [IllegalStateException] for a missing, corrupt or
 * half-downloaded file — as a recoverable miss: [onFailure] cleans up and logs the failure.
 * Cancellation is rethrown untouched.
 */
internal inline fun <T> tryConversation(onFailure: (RuntimeException) -> Unit, block: () -> T): T? =
    try {
        block()
    } catch (e: LiteRtLmJniException) {
        onFailure(e)
        null
    } catch (e: CancellationException) {
        throw e
    } catch (e: IllegalStateException) {
        onFailure(e)
        null
    }
