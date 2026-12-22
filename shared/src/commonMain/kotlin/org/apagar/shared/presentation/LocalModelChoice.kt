package org.apagar.shared.presentation

import org.apagar.shared.domain.model.InferenceBackend
import org.apagar.shared.domain.model.LocalModelMenu
import org.apagar.shared.domain.usecase.PrepareLocalInferenceUseCase

/**
 * The catalogue of on-device models and the one the user picked.
 *
 * The choice lives apart from the ViewModel because it is a small, self-contained concern: it
 * reads the menu the engine offers, switches the pinned option, and works out what to call the
 * model in the chat bubbles.
 */
class LocalModelChoice(private val useCase: PrepareLocalInferenceUseCase) {

    /** The models the engine can offer the user, best first, and the one that is pinned. */
    suspend fun menu(): LocalModelMenu = useCase.modelMenu()

    /**
     * Switches to [modelId].
     *
     * Returns false when the engine does not know that model, in which case the choice is left
     * untouched.
     */
    suspend fun select(modelId: String): Boolean = useCase.selectModel(modelId)

    /**
     * The name of the model that will answer, so the chat bubbles can say which runtime produced
     * the text.
     *
     * An explicitly chosen catalogue option wins; otherwise the platform's own model is named.
     * When neither applies, null is returned and the bubble shows a neutral label.
     */
    fun nameFor(menu: LocalModelMenu, backend: InferenceBackend): String? {
        val chosen = menu.options.firstOrNull { it.id == menu.selectedId }
        if (chosen != null) return chosen.displayName
        return when (backend) {
            InferenceBackend.GEMINI_NANO -> "Gemini Nano"
            else -> null
        }
    }
}
