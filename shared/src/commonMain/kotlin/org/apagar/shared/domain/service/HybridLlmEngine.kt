package org.apagar.shared.domain.service

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import org.apagar.shared.domain.model.BackendPreference
import org.apagar.shared.domain.model.DeviceSupport
import org.apagar.shared.domain.model.DownloadOutcome
import org.apagar.shared.domain.model.EngineAvailability
import org.apagar.shared.domain.model.InferenceBackend
import org.apagar.shared.domain.model.InferenceUnavailableReason
import org.apagar.shared.domain.model.LocalModelCatalogue
import org.apagar.shared.domain.model.LocalModelMenu
import org.apagar.shared.domain.model.LocalModelSelection
import org.apagar.shared.domain.model.PlatformModel
import org.apagar.shared.domain.repository.LocalModelSelectionRepository

/**
 * Routes a request to the best on-device runtime available.
 *
 * Prefer an installed platform engine over an automatic file selection. When both need downloads,
 * start with the lightweight Gemma option. Never switch engines to mask a generation failure.
 *
 * This class is pure Kotlin so the routing rules can be unit tested without a device.
 */
class HybridLlmEngine(
    private val primary: LlmEngine,
    private val fallback: LlmEngine,
    private val selection: LocalModelSelectionRepository? = null,
    private val unavailableSummary: String = NO_ENGINE_SUMMARY,
    initialPrompt: String = "",
    persistPrompt: (String) -> Boolean = { false },
) : UsageReportingEngine {

    /**
     * The engine that will serve the next request. It is resolved once, on the first call to
     * [support], and cached, because probing the primary can be expensive (it may start a system
     * service) and the answer does not change while the app is running.
     */
    private var resolved: LlmEngine? = null
    private val context = ConversationContext()
    override val instructions = LocalInstructions(initialPrompt, persistPrompt)
    override val cpuControl: CpuControl? get() = resolved?.cpuControl

    override val backend: InferenceBackend
        get() = resolved?.backend ?: InferenceBackend.NONE

    override suspend fun support(): DeviceSupport {
        val engine = resolve()
        return if (engine == null) {
            DeviceSupport(
                availability = EngineAvailability.UNAVAILABLE,
                summary = unavailableSummary,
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

    // App-owned files always belong to the file engine, even while Nano is selected.
    override suspend fun deleteModel(modelId: String): DownloadOutcome =
        if (modelId == PlatformModel.ID) DownloadOutcome.NotAvailable else fallback.deleteModel(modelId)

    override suspend fun deleteVariant(modelId: String, backend: InferenceBackend): DownloadOutcome =
        if (modelId == PlatformModel.ID) DownloadOutcome.NotAvailable else fallback.deleteVariant(modelId, backend)

    override fun selectBackend(modelId: String, preference: BackendPreference): Boolean =
        modelId != PlatformModel.ID && fallback.selectBackend(modelId, preference)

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
            cpuSettings = routedMenu?.cpuSettings,
            thinking = routedMenu?.thinking,
        )
    }

    override fun setThinking(modelId: String, enabled: Boolean): Boolean =
        resolved?.setThinking(modelId, enabled) == true

    override suspend fun selectModel(modelId: String): Boolean {
        // The choice goes to the engine that owns that model, which is not necessarily the one that
        // was routed to: picking a local model on a device that cannot run Nano is the whole point.
        val owner = listOf(primary, fallback).firstOrNull { engine ->
            engine.modelMenu().choices.any { it.id == modelId && it.enabled }
        } ?: return false
        val accepted = if (owner === primary && modelId == PlatformModel.ID) {
            // Nano is the default route, not a file the platform engine must select.
            selection?.save(LocalModelSelection())
            true
        } else {
            owner.selectModel(modelId)
        }
        if (accepted) {
            if (resolved !== owner) resolved?.releaseForSwitch()
            resolved = owner
            // Two catalogue models can share an engine, but never a conversation.
            context.clear()
        }
        return accepted
    }

    override fun generateStreamWithUsage(prompt: String, tokenBudget: Int): Flow<GenerationChunk> = flow {
        val engine = resolved ?: primary
        val input = context.promptFor(prompt, instructions.prompt, tokenBudget)
        var answer = ""
        var failed = false
        engine.generateStreamWithUsage(input, tokenBudget).collect { chunk ->
            when (chunk) {
                is GenerationChunk.Text -> answer = chunk.text
                is GenerationChunk.Failure -> failed = true
                is GenerationChunk.Usage -> Unit
            }
            emit(chunk)
        }
        // Text chunks are cumulative snapshots. Only commit the last one after normal completion.
        currentCoroutineContext().ensureActive()
        if (!failed) context.remember(prompt, answer)
    }

    override suspend fun warmUp(): Boolean = resolve()?.warmUp() == true

    override fun resetConversation() {
        context.clear()
        primary.resetConversation()
        fallback.resetConversation()
    }

    override fun close() {
        context.clear()
        primary.close()
        fallback.close()
    }

    private suspend fun resolve(): LlmEngine? {
        resolved?.let { return it }
        // The fallback knows its own catalogue, including browser-only ONNX models.
        val pinned = selection?.load()?.modelId
        val preferFile = pinned != null && fallback.modelMenu().effectiveId == pinned
        val engine = if (preferFile && fallback.support().availability != EngineAvailability.UNAVAILABLE) {
            fallback
        } else {
            when (primary.support().availability) {
                EngineAvailability.UNAVAILABLE -> fallback.takeUnless {
                    it.support().availability == EngineAvailability.UNAVAILABLE
                }
                EngineAvailability.DOWNLOADABLE -> {
                    val menu = fallback.modelMenu()
                    if (menu.effectiveId == LocalModelCatalogue.GEMMA_3_270M.id || menu.effectiveModelBytes != null) {
                        fallback
                    } else primary
                }
                else -> primary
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
