package org.apagar.shared.domain.service

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import org.apagar.shared.domain.model.DeviceSupport
import org.apagar.shared.domain.model.DownloadOutcome
import org.apagar.shared.domain.model.EngineAvailability
import org.apagar.shared.domain.model.InferenceBackend
import org.apagar.shared.domain.model.InferenceUnavailableReason
import org.apagar.shared.domain.model.LocalModelMenu
import org.apagar.shared.domain.model.LocalModelSelection
import org.apagar.shared.domain.model.PlatformModel
import org.apagar.shared.domain.model.SystemPrompt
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
    private val unavailableSummary: String = NO_ENGINE_SUMMARY,
    initialInstructions: String? = null,
    private val persistInstructions: (String?) -> Boolean = { false },
) : UsageReportingEngine {

    /**
     * The engine that will serve the next request. It is resolved once, on the first call to
     * [support], and cached, because probing the primary can be expensive (it may start a system
     * service) and the answer does not change while the app is running.
     */
    private var resolved: LlmEngine? = null
    private val context = ConversationContext()
    private var nativeConversationStarted = false
    override var systemPrompt: String = initialInstructions?.takeIf(SystemPrompt::valid) ?: SystemPrompt.DEFAULT
        private set

    override fun updateSystemPrompt(text: String): Boolean {
        if (!SystemPrompt.valid(text)) return false
        // LiteRT keeps its original instructions inside the native conversation.
        if (nativeConversationStarted && systemPrompt != text) {
            fallback.resetConversation()
            nativeConversationStarted = false
        }
        systemPrompt = text
        return persistInstructions(text.takeUnless { it == SystemPrompt.DEFAULT })
    }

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
        val accepted = if (owner === primary && modelId == PlatformModel.ID) {
            // Nano is the default route, not a file the platform engine must select.
            selection?.save(LocalModelSelection())
            true
        } else {
            owner.selectModel(modelId)
        }
        if (accepted) {
            if (resolved !== owner) resolved?.close()
            resolved = owner
            nativeConversationStarted = false
        }
        return accepted
    }

    override fun generateStreamWithUsage(prompt: String, tokenBudget: Int): Flow<GenerationChunk> = flow {
        val engine = resolved ?: primary
        // LiteRT retains its own conversation. Seed it once after a switch, not on every turn.
        val native = engine.backend == InferenceBackend.GEMMA_LITERT
        val instructions = systemPrompt.takeUnless { native && nativeConversationStarted }
        val messages = context.messages(prompt, tokenBudget, instructions)
        var answer = ""
        var failed = false
        engine.generateTurn(messages, tokenBudget).collect { chunk ->
            if (chunk is GenerationChunk.Text) answer = chunk.text
            if (chunk is GenerationChunk.Failure) failed = true
            emit(chunk)
        }
        if (!failed && answer.isNotBlank()) {
            context.remember(prompt, answer)
            nativeConversationStarted = native
        }
    }

    override suspend fun warmUp() {
        resolve()?.warmUp()
    }

    override fun resetConversation() {
        context.clear()
        nativeConversationStarted = false
        primary.resetConversation()
        fallback.resetConversation()
    }

    override fun close() {
        context.clear()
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
        // The fallback knows its own catalogue, including browser-only ONNX models.
        val pinned = selection?.load()?.modelId
        val preferFile = pinned != null && fallback.modelMenu().effectiveId == pinned
        val candidates = if (preferFile) listOf(fallback, primary) else listOf(primary, fallback)
        val engine = candidates.firstOrNull {
            it.support().availability != EngineAvailability.UNAVAILABLE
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
