package org.apagar.shared.presentation

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.apagar.shared.domain.model.BackendPreference
import org.apagar.shared.domain.model.LocalModelCatalogue
import org.apagar.shared.domain.model.LocalModelMenu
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

    fun refreshBackendMenu(scope: CoroutineScope, state: MutableStateFlow<LocalInferenceUiState>) {
        val current = state.value.modelMenu.effective ?: return
        if (current.backends == null) return
        scope.launch {
            val updated = menu()
            state.update { if (it.modelMenu.effective == current) it.copy(modelMenu = updated) else it }
        }
    }

    /** Null rejects the selection; an accepted preference need not change the running backend. */
    fun selectBackend(menu: LocalModelMenu, modelId: String, preference: BackendPreference): Boolean? {
        val options = menu.choices.firstOrNull { it.id == modelId }?.backends
        val next = options?.resolve(preference) ?: return null
        val accepted = useCase.backendControl?.select(modelId, preference) == true
        return if (accepted) next.backend != options.active else null
    }

    /** Select before resolving the previous route. Unsupported models are rejected by the engine. */
    suspend fun selectGemma3OnOpen() {
        select(LocalModelCatalogue.GEMMA_3_270M.id)
    }
}
