package org.apagar.shared.presentation

import org.apagar.shared.domain.model.LocalModelCatalogue
import org.apagar.shared.domain.model.LocalModelMenu
import org.apagar.shared.domain.model.PlatformModel
import org.apagar.shared.domain.usecase.PrepareLocalInferenceUseCase

/**
 * The models on offer and the one that will answer.
 *
 * This lives apart from the ViewModel because it is a small, self-contained concern: read the menu
 * the engine offers, and switch the pinned model.
 */
class LocalModelChoice(private val useCase: PrepareLocalInferenceUseCase) {

    /**
     * The models the engine can offer, together with the one that will answer.
     *
     * The engine works out which entry is effective — including when the user has pinned nothing and
     * the device chooses for itself — so the UI never has to guess.
     */
    suspend fun menu(): LocalModelMenu = useCase.modelMenu()

    /**
     * Switches to [modelId].
     *
     * Returns false when the engine does not know that model or cannot run it here, in which case
     * the choice is left untouched.
     */
    suspend fun select(modelId: String): Boolean = useCase.selectModel(modelId)

    /**
     * Opening the chat always starts on a Google model: a previously saved Qwen pin is only kept
     * for the current session, never re-armed on a fresh open. Switching back manually still works.
     */
    suspend fun preferGoogleOnOpen() {
        val current = menu()
        if (current.effectiveId != LocalModelCatalogue.QWEN3_0_6B.id) return
        val google = current.choices.firstOrNull {
            it.enabled && (it.id == PlatformModel.ID || it.id.startsWith("gemma-"))
        }
        if (google != null) select(google.id)
    }
}
