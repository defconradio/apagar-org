package org.apagar.shared.data.service

import android.content.Context
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import io.github.aakira.napier.Napier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.apagar.shared.domain.model.DeviceSupport
import org.apagar.shared.domain.model.DownloadOutcome
import org.apagar.shared.domain.model.EngineAvailability
import org.apagar.shared.domain.model.GemmaModelConfig
import org.apagar.shared.domain.model.InferenceBackend
import org.apagar.shared.domain.model.InferenceUnavailableReason
import org.apagar.shared.domain.model.LocalModelCatalogue
import org.apagar.shared.domain.model.LocalModelOption
import org.apagar.shared.domain.service.GenerationChunk
import org.apagar.shared.domain.service.LlmEngine

/**
 * Android on-device engine backed by LiteRT-LM running an open-weights model in-process.
 *
 * This is the fallback for devices that cannot run Gemini Nano: Nano needs the AICore system
 * service, which only exists on Google's supported hardware matrix, while an open-weights model is
 * something the app can run itself on any device with enough memory.
 *
 * The model is **never** bundled in the APK. Depending on the option it is a few hundred megabytes
 * to a few gigabytes, so it is downloaded on demand into the app's private storage and reused
 * afterwards. [LlmEngine.downloadModel] performs that download and [LlmEngine.deleteModel] removes
 * it again, so a user who no longer wants on-device inference can reclaim the space.
 *
 * Which model is used depends on the device: the catalogue is ordered best-first and the first
 * option whose RAM requirement the device meets is chosen. Inference prefers the GPU backend and
 * falls back to the CPU when the GPU cannot run the model — some devices advertise a GPU that the
 * runtime cannot use.
 */
class LiteRtLlmEngine(
    private val context: Context,
    private val config: GemmaModelConfig = GemmaModelConfig(),
    private val deviceCapabilities: DeviceCapabilities = DeviceCapabilities.from(context),
) : LlmEngine {

    override val backend: InferenceBackend = InferenceBackend.GEMMA_LITERT

    private var engine: Engine? = null
    private var conversation: Conversation? = null

    /**
     * The option this device can run, resolved once. A pinned [GemmaModelConfig.modelId] wins; an
     * explicit [GemmaModelConfig.modelUrl] overrides the download source but not the RAM gate.
     */
    private val selected: LocalModelOption? by lazy {
        val pinned = config.modelId.takeIf { it.isNotBlank() }?.let { LocalModelCatalogue.byId(it) }
        pinned ?: LocalModelCatalogue.all.firstOrNull {
            deviceCapabilities.totalMemoryBytes >= it.minTotalMemoryBytes
        }
    }

    /** The storage for the selected model, or null when no option fits the device. */
    private val store: LocalModelStore? by lazy {
        selected?.let { option ->
            LocalModelStore(
                context = context,
                option = option,
                downloadUrl = config.modelUrl.takeIf { it.isNotBlank() } ?: option.downloadUrl,
            )
        }
    }

    override suspend fun support(): DeviceSupport {
        val option = selected
        val storage = store
        return when {
            option == null || storage == null -> DeviceSupport(
                availability = EngineAvailability.UNAVAILABLE,
                summary = "Este dispositivo no tiene memoria suficiente para ejecutar un modelo local.",
                reason = InferenceUnavailableReason.DEVICE_UNSUPPORTED,
                backend = backend,
            )
            // No download source is configured, so the model can never be fetched. Reporting
            // DOWNLOADABLE here would offer the user a button that cannot work.
            storage.url().isBlank() -> DeviceSupport(
                availability = EngineAvailability.UNAVAILABLE,
                summary = "No hay una fuente de descarga configurada para el modelo local.",
                reason = InferenceUnavailableReason.DEVICE_UNSUPPORTED,
                backend = backend,
            )
            storage.isDownloaded() -> DeviceSupport(
                availability = EngineAvailability.AVAILABLE,
                summary = "${option.displayName} está listo y se ejecuta en este dispositivo.",
                backend = backend,
            )
            else -> DeviceSupport(
                availability = EngineAvailability.DOWNLOADABLE,
                summary = "Este dispositivo no tiene Gemini Nano, pero puede ejecutar " +
                    "${option.displayName}. La descarga del modelo es de unos " +
                    "${option.sizeMegabytes} MB.",
                canDownload = true,
                backend = backend,
            )
        }
    }

    override suspend fun downloadModel(onProgress: (Float?) -> Unit): DownloadOutcome {
        val storage = store
        return if (storage == null || support().availability != EngineAvailability.DOWNLOADABLE) {
            DownloadOutcome.NotAvailable
        } else {
            withContext(Dispatchers.IO) {
                ModelDownloader.download(storage.url(), storage.file, onProgress)
            }
        }
    }

    override suspend fun deleteModel(): DownloadOutcome {
        val storage = store ?: return DownloadOutcome.NotAvailable
        return withContext(Dispatchers.IO) {
            // Release the runtime first: a mapped model file cannot be deleted on some platforms.
            close()
            if (storage.delete()) {
                DownloadOutcome.Completed
            } else {
                DownloadOutcome.Failed("No se pudo eliminar el modelo descargado")
            }
        }
    }

    override fun generateStream(prompt: String, tokenBudget: Int): Flow<String> =
        generateStreamWithUsage(prompt, tokenBudget)
            .filterIsInstance<GenerationChunk.Text>()
            .map { it.text }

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
        // Loading a multi-gigabyte model takes many seconds, so doing it while the user is still
        // typing moves that cost off the critical path. Failure is non-fatal: the model simply loads
        // on first use.
        withContext(Dispatchers.IO) {
            runCatching { ensureConversation() }
                .onFailure { Napier.w("El precalentamiento del modelo local falló", it) }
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
        val storage = store ?: return null
        val gpu = createEngine(Backend.GPU(), storage.file.absolutePath)
        return if (gpu != null) {
            Napier.i("El modelo local se ejecuta con el backend GPU")
            gpu
        } else {
            Napier.w("El backend GPU no está disponible; se usará la CPU")
            createEngine(Backend.CPU(), storage.file.absolutePath)
        }
    }

    private fun createEngine(backend: Backend, modelPath: String): Conversation? = try {
        val config = EngineConfig(
            modelPath = modelPath,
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
        Napier.w("No se pudo inicializar el modelo local", e)
        null
    }
}
