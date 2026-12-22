package org.apagar.shared.data.service

import android.content.Context
import com.google.ai.edge.litertlm.Conversation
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
import org.apagar.shared.domain.model.LocalModelChooser
import org.apagar.shared.domain.model.LocalModelMenu
import org.apagar.shared.domain.model.LocalModelSelection
import org.apagar.shared.domain.repository.LocalModelSelectionRepository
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
    private val selectionRepository: LocalModelSelectionRepository? = null,
    private val deviceCapabilities: DeviceCapabilities = DeviceCapabilities.from(context),
) : LlmEngine {

    override val backend: InferenceBackend = InferenceBackend.GEMMA_LITERT

    /** Owns the loaded runtime, its backend and its conversation. */
    private val runtime = LiteRtRuntime(context)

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
                summary = "Este dispositivo no tiene Gemini Nano, pero puede ejecutar " +
                    "${option.displayName}. La descarga del modelo es de unos " +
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
                ModelDownloader.download(storage.url(), storage.file, onProgress)
            }
        }
    }

    /**
     * The catalogue options, each marked with whether this device has the memory to host it.
     *
     * An option that does not fit is still listed, disabled and explained: hiding it would leave the
     * user unable to tell a missing model from a broken app.
     */
    override suspend fun modelMenu(): LocalModelMenu {
        val selected = selectionRepository?.load()?.modelId
        val effective = selected ?: resolver.option()?.id
        val storage = resolver.store()
        return LocalModelMenu(
            choices = LocalModelChooser.choices(deviceCapabilities.totalMemoryBytes),
            effectiveId = effective,
            // The menu describes the file that is actually on disk, so the action row can offer to
            // fetch or delete the right one.
            effectiveModelBytes = storage?.file?.takeIf { it.isFile }?.length(),
        )
    }

    override suspend fun selectModel(modelId: String): Boolean {
        val option = LocalModelCatalogue.byId(modelId) ?: return false
        // A model the device cannot hold would be killed by the kernel mid-generation, so it is
        // refused here rather than after a multi-gigabyte download.
        val fits = LocalModelChooser.fits(option, deviceCapabilities.totalMemoryBytes)
        return if (fits) {
            // Switching models invalidates the loaded runtime, so it is released and the next
            // generation loads the new one.
            close()
            selectionRepository?.save(LocalModelSelection(modelId = option.id))
            true
        } else {
            false
        }
    }

    override suspend fun deleteModel(): DownloadOutcome {
        val storage = resolver.store() ?: return DownloadOutcome.NotAvailable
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
        runtime.close()
    }

    /** Loads the model on first use and keeps it alive for the rest of the session. */
    private suspend fun ensureConversation(): Conversation? {
        val existing = runtime.current()
        val storage = resolver.store()
        val modelPath = storage?.file?.absolutePath
        val canRun = support().availability == EngineAvailability.AVAILABLE
        return if (existing != null) {
            existing
        } else if (modelPath != null && canRun) {
            withContext(Dispatchers.IO) { runtime.open(modelPath) }
        } else {
            null
        }
    }
}
