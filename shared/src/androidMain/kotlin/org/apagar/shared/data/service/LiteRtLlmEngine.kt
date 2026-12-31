package org.apagar.shared.data.service

import android.content.Context
import com.google.ai.edge.litertlm.Conversation
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.apagar.shared.domain.model.DeviceSupport
import org.apagar.shared.domain.model.DownloadOutcome
import org.apagar.shared.domain.model.EngineAvailability
import org.apagar.shared.domain.model.GemmaModelConfig
import org.apagar.shared.domain.model.InferenceBackend
import org.apagar.shared.domain.model.InferenceUnavailableReason
import org.apagar.shared.domain.model.LocalModelCatalogue
import org.apagar.shared.domain.model.LocalModelChooser
import org.apagar.shared.domain.model.LocalModelMenu
import org.apagar.shared.domain.model.LocalModelOption
import org.apagar.shared.domain.model.LocalModelSelection
import org.apagar.shared.domain.repository.LocalModelSelectionRepository
import org.apagar.shared.domain.service.ChatExchange
import org.apagar.shared.domain.service.ChatTurn
import org.apagar.shared.domain.service.GenerationChunk
import org.apagar.shared.domain.service.LlmEngine
import org.apagar.shared.domain.service.ThinkingControl
import org.apagar.shared.domain.service.TurnBasedEngine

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
 * [LocalModelResolver] chooses a model independently of the menu order. Gemma 3 270M uses the CPU;
 * other LiteRT models use the GPU without a CPU retry.
 */
@Suppress("TooManyFunctions")
class LiteRtLlmEngine(
    private val context: Context,
    private val config: GemmaModelConfig = GemmaModelConfig(),
    private val selectionRepository: LocalModelSelectionRepository? = null,
    private val deviceCapabilities: DeviceCapabilities = DeviceCapabilities.from(context),
) : TurnBasedEngine {

    override val backend: InferenceBackend = InferenceBackend.GEMMA_LITERT

    /** Owns the loaded runtime, its backend and its conversation. */
    private val runtime = LiteRtRuntime(context)
    private val runtimeMutex = Mutex()
    private val thinking = LiteRtThinkingPreferences(context.getSharedPreferences("local_ai", Context.MODE_PRIVATE))

    /** Works out which model to run and where it lives. */
    private val resolver = LocalModelResolver(
        context = context,
        config = config,
        selectionRepository = selectionRepository,
        deviceCapabilities = deviceCapabilities,
    )

    override suspend fun support(): DeviceSupport {
        val option = resolver.option()
        val storage = resolver.store()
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
                summary = "La descarga de ${option.displayName} es de unos " +
                    "${option.sizeMegabytes} MB.",
                canDownload = true,
                backend = backend,
            )
        }
    }

    override suspend fun downloadModel(onProgress: (Float?) -> Unit): DownloadOutcome {
        val storage = resolver.store()
        return if (storage == null || support().availability != EngineAvailability.DOWNLOADABLE) {
            DownloadOutcome.NotAvailable
        } else {
            withContext(Dispatchers.IO) {
                ModelDownloader.download(storage.url(), storage.file, storage.option, onProgress)
            }
        }
    }

    /**
     * The catalogue options, each marked with whether this device has the memory to host it.
     *
     * An option that does not fit is still listed, disabled and explained: hiding it would leave the
     * user unable to tell a missing model from a broken app.
     */
    override suspend fun modelMenu(): LocalModelMenu = withContext(Dispatchers.IO) {
        val option = resolver.option()
        LocalModelMenu(
            choices = LocalModelChooser.choices(
                deviceCapabilities.totalMemoryBytes, deviceCapabilities.installedMemoryBytes,
            ).map { choice ->
                val storage = resolver.storeFor(checkNotNull(LocalModelCatalogue.byId(choice.id)))
                choice.copy(downloadedBytes = storage.file.takeIf { storage.isDownloaded() }?.length())
            },
            effectiveId = option?.id,
            thinking = option?.let(thinking::configFor)?.enableThinking,
        )
    }

    override val thinkingControl = ThinkingControl(thinking::save)

    override suspend fun selectModel(modelId: String): Boolean {
        val option = LocalModelCatalogue.byId(modelId) ?: return false
        // A model the device cannot hold would be killed by the kernel mid-generation, so it is
        // refused here rather than after a multi-gigabyte download.
        val fits = LocalModelChooser.fits(
            option, deviceCapabilities.totalMemoryBytes, deviceCapabilities.installedMemoryBytes,
        )
        return if (fits) {
            // Switching models invalidates the loaded runtime, so it is released and the next
            // generation loads the new one.
            withContext(Dispatchers.IO) {
                runtimeMutex.withLock {
                    runtime.close()
                    selectionRepository?.save(LocalModelSelection(modelId = option.id))
                    true
                }
            }
        } else {
            false
        }
    }

    override suspend fun deleteModel(modelId: String): DownloadOutcome {
        val option = LocalModelCatalogue.byId(modelId) ?: return DownloadOutcome.NotAvailable
        val storage = resolver.storeFor(option)
        return withContext(Dispatchers.IO) {
            runtimeMutex.withLock {
                if (!storage.isDownloaded()) return@withLock DownloadOutcome.NotAvailable
                // Release the runtime first: a mapped model file cannot be deleted on some platforms.
                if (resolver.option()?.id == modelId) runtime.close()
                if (storage.delete()) {
                    return@withLock DownloadOutcome.Completed
                }
                return@withLock DownloadOutcome.Failed("No se pudo eliminar el modelo descargado")
            }
        }
    }

    override fun generateTurn(turn: ChatTurn): Flow<GenerationChunk> = flow {
        // Keep the native conversation alive until streaming finishes or is cancelled.
        runtimeMutex.withLock {
            // Reuse the loaded engine, not the native conversation containing the last reply.
            runtime.resetConversation()
            val (active, option) = ensureConversation(turn.history) ?: run {
                emit(GenerationChunk.Failure("No se pudo abrir el modelo local. Revisa la memoria disponible."))
                return@withLock
            }
            val last = StringBuilder()
            val reasoning = thinking.configFor(option)
            active.sendMessageStream(
                turn.currentPrompt,
                extraContext = reasoning?.let { mapOf("enable_thinking" to it.enableThinking) }.orEmpty(),
                thinkingConfig = reasoning,
                maxOutputToken = if (reasoning?.enableThinking == true) THINKING_TURN_LIMIT else null,
            )
                .cancelNativeOnStop(active::cancelProcess)
                .collect { message ->
                    val text = message.textOrEmpty()
                    if (text.isNotEmpty()) {
                        last.append(text)
                        emit(GenerationChunk.Text(last.toString()))
                    }
                }
            if (last.isEmpty()) emit(GenerationChunk.Text(""))
            // Count only the visible answer, not LiteRT's separate thought channel.
            emit(GenerationChunk.Usage(outputTokens = null, promptTokens = null))
        }
    }.flowOn(Dispatchers.Default)

    override suspend fun warmUp(): Boolean {
        // Let the picker close and skip intermediate selections before entering blocking JNI.
        delay(PRELOAD_DELAY_MS)
        return runtimeMutex.withLock {
            runCatching { ensureConversation() != null }.getOrElse {
                if (it is CancellationException) throw it
                Napier.w("El precalentamiento del modelo local falló", it)
                false
            }
        }
    }

    override fun resetConversation() = runtime.resetConversation()

    override suspend fun releaseForSwitch() = withContext(Dispatchers.IO) {
        runtimeMutex.withLock { runtime.close() }
    }

    // Terminal cleanup cannot suspend: ViewModel.onCleared may run after viewModelScope was
    // cancelled, so this launches its own coroutine instead of racing the caller's scope.
    override fun close() {
        CoroutineScope(Dispatchers.IO).launch { releaseForSwitch() }
    }

    /** Loads the model on first use and keeps it alive for the rest of the session. */
    private suspend fun ensureConversation(
        history: List<ChatExchange> = emptyList(),
    ): Pair<Conversation, LocalModelOption>? = withContext(Dispatchers.IO) {
        val storage = resolver.store()?.takeIf { it.isDownloaded() } ?: return@withContext null
        runtime.open(storage.file.absolutePath, storage.option, history)?.let { it to storage.option }
    }
}

/** LiteRT counts both reasoning and answer tokens toward the output limit. */
private const val THINKING_TURN_LIMIT = 512

/** Delay before a warm-up load, so a model being switched away from never starts loading. */
private const val PRELOAD_DELAY_MS = 600L

/**
 * LiteRT-LM 0.19.1's `awaitClose` never calls `cancelProcess`, so a cancelled collection leaves the
 * native job running. Cancelling it here must happen before [runtimeMutex] releases, or the next
 * turn starts while the old one still owns the conversation.
 */
internal fun <T> Flow<T>.cancelNativeOnStop(cancel: () -> Unit): Flow<T> =
    onCompletion { cause ->
        if (cause is CancellationException) {
            runCatching { cancel() }.onFailure { cause.addSuppressed(it) }
        }
    }
