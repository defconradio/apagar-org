package org.apagar.shared.data.service

import android.content.Context
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import io.github.aakira.napier.Napier
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import org.apagar.shared.domain.model.DeviceSupport
import org.apagar.shared.domain.model.DownloadOutcome
import org.apagar.shared.domain.model.EngineAvailability
import org.apagar.shared.domain.model.InferenceBackend
import org.apagar.shared.domain.model.InferenceUnavailableReason
import org.apagar.shared.domain.service.GenerationChunk
import org.apagar.shared.domain.service.LlmEngine

/**
 * Android on-device engine backed by LiteRT-LM running Gemma in-process.
 *
 * This is the fallback for devices that cannot run Gemini Nano: Nano needs the AICore system
 * service, which only exists on Google's supported hardware matrix, while Gemma is an open-weights
 * model the app can run itself on any device with enough memory.
 *
 * The model is **never** bundled in the APK. Gemma 4 E2B is around 2.4 GB, so it is downloaded on
 * demand into the app's private storage and reused afterwards. [LlmEngine.downloadModel] performs
 * that download; [support] reports [EngineAvailability.DOWNLOADABLE] until it completes.
 *
 * Inference prefers the GPU backend and falls back to the CPU when the GPU cannot run the model —
 * some devices advertise a GPU that the runtime cannot use for this model.
 */
class LiteRtLlmEngine(
    private val context: Context,
    private val modelUrl: String,
    private val modelFileName: String = DEFAULT_MODEL_FILE_NAME,
    private val deviceCapabilities: DeviceCapabilities = DeviceCapabilities.from(context),
) : LlmEngine {

    override val backend: InferenceBackend = InferenceBackend.GEMMA_LITERT

    private val modelFile: File get() = File(context.filesDir, modelFileName)

    private var engine: Engine? = null
    private var conversation: Conversation? = null

    override suspend fun support(): DeviceSupport = when {
        !deviceCapabilities.canRunLargeModel -> unavailable(LOW_MEMORY_SUMMARY)
        // No download source is configured, so the model can never be fetched. Reporting
        // DOWNLOADABLE here would offer the user a button that cannot work.
        modelUrl.isBlank() -> unavailable(NO_MODEL_SOURCE_SUMMARY)
        modelFile.isFile && modelFile.length() > 0L -> DeviceSupport(
            availability = EngineAvailability.AVAILABLE,
            summary = READY_SUMMARY,
            backend = backend,
        )
        else -> DeviceSupport(
            availability = EngineAvailability.DOWNLOADABLE,
            summary = DOWNLOADABLE_SUMMARY,
            canDownload = true,
            backend = backend,
        )
    }

    private fun unavailable(summary: String): DeviceSupport = DeviceSupport(
        availability = EngineAvailability.UNAVAILABLE,
        summary = summary,
        reason = InferenceUnavailableReason.DEVICE_UNSUPPORTED,
        backend = backend,
    )

    override suspend fun downloadModel(onProgress: (Float?) -> Unit): DownloadOutcome {
        if (support().availability != EngineAvailability.DOWNLOADABLE) {
            return DownloadOutcome.NotAvailable
        }
        return withContext(Dispatchers.IO) {
            ModelDownloader.download(modelUrl, modelFile, onProgress)
        }
    }

    override fun generateStream(prompt: String, tokenBudget: Int): Flow<String> = flow {
        val active = ensureConversation() ?: return@flow
        val last = StringBuilder()
        active.sendMessageAsync(prompt).collect { message ->
            val text = message.textOrEmpty()
            if (text.isEmpty()) return@collect
            last.append(text)
            emit(last.toString())
        }
        if (last.isEmpty()) emit("")
    }.flowOn(Dispatchers.Default)

    override fun generateStreamWithUsage(
        prompt: String,
        tokenBudget: Int,
    ): Flow<GenerationChunk> = flow {
        val active = ensureConversation() ?: return@flow
        val last = StringBuilder()
        active.sendMessageAsync(prompt).collect { message ->
            val text = message.textOrEmpty()
            if (text.isNotEmpty()) {
                last.append(text)
                emit(GenerationChunk.Text(last.toString()))
            }
        }
        if (last.isEmpty()) emit(GenerationChunk.Text(""))
        // LiteRT-LM 0.19 does not report token accounting, so the caller's character heuristic
        // stands and the figure is shown as an estimate.
        emit(GenerationChunk.Usage(outputTokens = null, promptTokens = null))
    }.flowOn(Dispatchers.Default)

    override suspend fun warmUp() {
        // Loading a 2.4 GB model takes many seconds, so doing it while the user is still typing
        // moves that cost off the critical path. Failure is non-fatal: the model simply loads on
        // first use.
        withContext(Dispatchers.IO) {
            runCatching { ensureConversation() }
                .onFailure { Napier.w("El precalentamiento de Gemma falló", it) }
        }
    }

    override fun close() {
        runCatching { conversation?.close() }
        runCatching { engine?.close() }
        conversation = null
        engine = null
    }

    /** Loads the model on first use and keeps it alive for the rest of the session. */
    private suspend fun ensureConversation(): Conversation? {
        val existing = conversation
        return if (existing != null) {
            existing
        } else if (support().availability != EngineAvailability.AVAILABLE) {
            null
        } else {
            withContext(Dispatchers.IO) { createConversation() }
        }
    }

    /**
     * Creates the engine, preferring the GPU and falling back to the CPU.
     *
     * The GPU backend needs vendor native libraries that some devices do not provide, so a failure
     * there is expected rather than exceptional; the CPU backend works everywhere, just slower.
     */
    private fun createConversation(): Conversation? {
        createEngine(Backend.GPU())?.let { gpu ->
            Napier.i("Gemma se ejecuta con el backend GPU")
            return gpu
        }
        Napier.w("El backend GPU no está disponible; se usará la CPU")
        return createEngine(Backend.CPU())
    }

    private fun createEngine(backend: Backend): Conversation? = try {
        val config = EngineConfig(
            modelPath = modelFile.absolutePath,
            backend = backend,
            cacheDir = context.cacheDir.absolutePath,
        )
        val created = Engine(config)
        created.initialize()
        engine = created
        created.createConversation().also { conversation = it }
    } catch (e: IllegalStateException) {
        // LiteRT-LM signals a missing, corrupt or half-downloaded model by throwing when the engine
        // is created or initialized. Catching it keeps the app alive: the caller sees an empty
        // stream and reports the failure instead of the app crashing.
        Napier.w("No se pudo inicializar Gemma", e)
        null
    }

    private companion object {
        /** Name of the model file inside the app's private storage. */
        const val DEFAULT_MODEL_FILE_NAME = "gemma-4-E2B-it.litertlm"

        const val READY_SUMMARY = "Gemma 4 E2B está listo y se ejecuta en este dispositivo."
        const val DOWNLOADABLE_SUMMARY =
            "Este dispositivo no tiene Gemini Nano, pero puede ejecutar Gemma 4 E2B. " +
                "La descarga del modelo es de unos 2.4 GB."
        const val LOW_MEMORY_SUMMARY =
            "Este dispositivo no tiene memoria suficiente para ejecutar Gemma 4 E2B."
        const val NO_MODEL_SOURCE_SUMMARY =
            "No hay una fuente de descarga configurada para el modelo Gemma."
    }
}
