package org.apagar.shared.domain.service

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.map
import org.apagar.shared.domain.model.DeviceSupport
import org.apagar.shared.domain.model.DownloadOutcome
import org.apagar.shared.domain.model.EngineAvailability
import org.apagar.shared.domain.model.InferenceBackend
import org.apagar.shared.domain.model.InferenceUnavailableReason
import org.apagar.shared.domain.model.LocalModelMenu
import org.apagar.shared.domain.model.LocalModelSelection
import org.apagar.shared.domain.model.PlatformModel
import org.apagar.shared.domain.repository.LocalModelSelectionRepository

/**
 * Routes a request to the best on-device runtime available.
 *
 * The primary engine is preferred whenever it can run — on a device with the AICore service, Gemini
 * Nano is faster and costs nothing to ship. The fallback only takes over when the primary is
 * *incapable*, never when it merely failed: a transient error in the primary is reported to the user
 * instead of being silently masked by a slower model that would hide the real problem.
 *
 * This class is pure Kotlin so the routing rules can be unit tested without a device.
 */
class HybridLlmEngine(
    private val primary: LlmEngine,
    private val fallback: LlmEngine,
    private val selection: LocalModelSelectionRepository? = null,
) : LlmEngine {

    /**
     * The engine that will serve the next request. It is resolved once, on the first call to
     * [support], and cached, because probing the primary can be expensive (it may start a system
     * service) and the answer does not change while the app is running.
     */
    private var resolved: LlmEngine? = null

    override val backend: InferenceBackend
        get() = resolved?.backend ?: InferenceBackend.NONE

    override suspend fun support(): DeviceSupport {
        val engine = resolve()
        return if (engine == null) {
            DeviceSupport(
                availability = EngineAvailability.UNAVAILABLE,
                summary = NO_ENGINE_SUMMARY,
                reason = InferenceUnavailableReason.DEVICE_UNSUPPORTED,
                backend = InferenceBackend.NONE,
            )
        } else {
            engine.support()
        }
    }

    override suspend fun downloadModel(onProgress: (Float?) -> Unit): DownloadOutcome {
        val engine = resolve() ?: return DownloadOutcome.NotAvailable
        return engine.downloadModel(onProgress)
    }

    override suspend fun deleteModel(): DownloadOutcome {
        // The model lives in whichever engine was selected, so the deletion goes there.
        val engine = resolve() ?: return DownloadOutcome.NotAvailable
        return engine.deleteModel()
    }

    /**
     * Every model either engine can run, so the chooser shows the whole picture.
     *
     * Both engines are asked, not just the one that was routed to: on a device without AICore the
     * platform model must still appear, disabled and explained, rather than vanishing and leaving
     * the user to guess why. The routing decision is made from the availability the engines report,
     * which is what [effectiveId] reflects.
     */
    override suspend fun modelMenu(): LocalModelMenu {
        val routed = resolve()
        val engines = listOf(primary, fallback)
        val menus = engines.map { it.modelMenu() }
        val choices = menus.flatMap { it.choices }.distinctBy { it.id }
        val routedIndex = engines.indexOfFirst { it === routed }
        val routedMenu = menus.getOrNull(routedIndex)
        return LocalModelMenu(
            choices = choices,
            effectiveId = routedMenu?.effectiveId,
            effectiveModelBytes = routedMenu?.effectiveModelBytes,
        )
    }

    override suspend fun selectModel(modelId: String): Boolean {
        // The choice goes to the engine that owns that model, which is not necessarily the one that
        // was routed to: picking a local model on a device that cannot run Nano is the whole point.
        val owner = listOf(primary, fallback).firstOrNull { engine ->
            engine.modelMenu().choices.any { it.id == modelId && it.enabled }
        } ?: return false
        if (owner === primary && modelId == PlatformModel.ID) {
            // Nano is the default route, not a file the platform engine must select.
            selection?.save(LocalModelSelection())
            if (resolved === fallback) fallback.close()
        } else if (!owner.selectModel(modelId)) {
            return false
        }
        resolved = owner
        return true
    }


    override fun generateStream(prompt: String, tokenBudget: Int): Flow<String> =
        generateStreamWithUsage(prompt, tokenBudget)
            .filterIsInstance<GenerationChunk.Text>()
            .map { it.text }

    override fun generateStreamWithUsage(prompt: String, tokenBudget: Int): Flow<GenerationChunk> {
        val engine = resolved
        return if (engine == null) {
            // The caller is expected to consult [support] first; if it did not, use the primary
            // rather than dropping the request.
            primary.generateStreamWithUsage(prompt, tokenBudget)
        } else {
            engine.generateStreamWithUsage(prompt, tokenBudget)
        }
    }

    override suspend fun warmUp() {
        resolve()?.warmUp()
    }

    override fun resetConversation() {
        primary.resetConversation()
        fallback.resetConversation()
    }

    override fun close() {
        primary.close()
        fallback.close()
    }

    /**
     * Without an explicit file selection, the primary wins whenever it reports itself as available, as
     * downloadable, or as currently downloading; the fallback is used only when the primary cannot
     * run here at all.
     */
    private suspend fun resolve(): LlmEngine? {
        resolved?.let { return it }
        val pinned = selection?.load()?.resolve()
        if (pinned != null && fallback.modelMenu().effectiveId == pinned.id &&
            fallback.support().availability != EngineAvailability.UNAVAILABLE
        ) {
            resolved = fallback
            return fallback
        }
        val primarySupport = primary.support()
        val engine = when (primarySupport.availability) {
            EngineAvailability.AVAILABLE,
            EngineAvailability.DOWNLOADABLE,
            EngineAvailability.DOWNLOADING,
            -> primary

            EngineAvailability.UNAVAILABLE -> {
                val fallbackSupport = fallback.support()
                if (fallbackSupport.availability == EngineAvailability.AVAILABLE ||
                    fallbackSupport.availability == EngineAvailability.DOWNLOADABLE
                ) {
                    fallback
                } else {
                    null
                }
            }
        }
        resolved = engine
        return engine
    }

    private companion object {
        /** Shown when neither the primary nor the fallback can run on this device. */
        const val NO_ENGINE_SUMMARY =
            "Este dispositivo no puede ejecutar IA local: ningún motor local está disponible aquí."
    }
}
