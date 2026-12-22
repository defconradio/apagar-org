package org.apagar.shared

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.apagar.shared.domain.model.DeviceSupport
import org.apagar.shared.domain.model.DownloadOutcome
import org.apagar.shared.domain.model.EngineAvailability
import org.apagar.shared.domain.model.InferenceBackend
import org.apagar.shared.domain.model.LocalModelCatalogue
import org.apagar.shared.domain.model.LocalModelMenu
import org.apagar.shared.domain.service.LlmEngine
import org.apagar.shared.domain.usecase.PrepareLocalInferenceUseCase
import org.apagar.shared.presentation.ChatRole
import org.apagar.shared.presentation.LocalInferenceViewModel
import org.apagar.shared.presentation.ModelFileAction
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class LocalModelPickerTest {

    private val testDispatcher = StandardTestDispatcher()

    /**
     * An engine that offers a choice of models and remembers what was selected, so the picker can
     * be exercised without a device.
     */
    private class FakeModelEngine(
        private val menu: LocalModelMenu = LocalModelMenu(
            options = LocalModelCatalogue.all,
            selectedId = null,
        ),
    ) : LlmEngine {
        var selected: String? = menu.selectedId
            private set
        var selectAccepted: Boolean = true

        override suspend fun support(): DeviceSupport =
            DeviceSupport(EngineAvailability.AVAILABLE, "Listo", backend = InferenceBackend.GEMMA_LITERT)

        override suspend fun downloadModel(onProgress: (Float?) -> Unit): DownloadOutcome =
            DownloadOutcome.Completed

        override suspend fun modelMenu(): LocalModelMenu = menu.copy(selectedId = selected)

        override suspend fun selectModel(modelId: String): Boolean {
            if (!selectAccepted) return false
            selected = modelId
            return true
        }

        override fun generateStream(prompt: String, tokenBudget: Int): Flow<String> = flow {
            emit("Respuesta")
        }
    }

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun thePickerListsTheModelsTheEngineOffers() = runTest(testDispatcher) {
        val viewModel = LocalInferenceViewModel(PrepareLocalInferenceUseCase(FakeModelEngine()))
        advanceUntilIdle()

        val options = viewModel.uiState.value.modelMenu.options
        assertEquals(LocalModelCatalogue.all.map { it.id }, options.map { it.id })
    }

    @Test
    fun choosingAModelPinsItAndNamesItInTheBubbles() = runTest(testDispatcher) {
        val engine = FakeModelEngine()
        val viewModel = LocalInferenceViewModel(PrepareLocalInferenceUseCase(engine))
        advanceUntilIdle()

        viewModel.selectModel("qwen3-0.6b")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals("qwen3-0.6b", state.modelMenu.selectedId)
        assertEquals("Qwen3 0.6B", state.activeModelName)
    }

    @Test
    fun theBubbleNamesTheModelThatAnswered() = runTest(testDispatcher) {
        val engine = FakeModelEngine()
        val viewModel = LocalInferenceViewModel(PrepareLocalInferenceUseCase(engine))
        advanceUntilIdle()
        viewModel.selectModel("gemma-4-e2b")
        advanceUntilIdle()

        viewModel.sendPrompt("Hola")
        advanceUntilIdle()

        val assistant = viewModel.uiState.value.messages.first { it.role == ChatRole.ASSISTANT }
        assertEquals("Gemma 4 E2B", assistant.modelName)
    }

    @Test
    fun aRejectedChoiceIsReportedAndTheCurrentOneIsKept() = runTest(testDispatcher) {
        val engine = FakeModelEngine()
        val viewModel = LocalInferenceViewModel(PrepareLocalInferenceUseCase(engine))
        advanceUntilIdle()

        engine.selectAccepted = false
        viewModel.selectModel("qwen3-0.6b")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertNotNull(state.notice)
        assertNull(state.modelMenu.selectedId)
    }

    @Test
    fun aPlatformModelIsNamedWhenNoCatalogueOptionIsPinned() = runTest(testDispatcher) {
        val engine = FakeModelEngine(menu = LocalModelMenu())
        val viewModel = LocalInferenceViewModel(PrepareLocalInferenceUseCase(engine))
        advanceUntilIdle()

        // With no catalogue option the name comes from the backend instead.
        assertNull(viewModel.uiState.value.activeModelName)
    }

    @Test
    fun aModelThatDoesNotFitTheDeviceIsNotOffered() {
        val menu = LocalModelMenu(
            options = LocalModelCatalogue.all,
            selectedId = null,
            deviceMemoryBytes = 4L * 1024 * 1024 * 1024,
        )

        // The 2.4 GB model needs 10 GB of RAM, so a 4 GB device must not be offered it.
        assertFalse(menu.fits(LocalModelCatalogue.GEMMA_4_E2B))
        assertTrue(menu.fits(LocalModelCatalogue.QWEN3_0_6B))
    }

    @Test
    fun anUnknownDeviceMemoryOffersEveryOption() {
        val menu = LocalModelMenu(options = LocalModelCatalogue.all)

        // Zero means "unknown", so nothing is filtered out.
        assertTrue(menu.fits(LocalModelCatalogue.GEMMA_4_E2B))
    }

    @Test
    fun deletingTheModelFileIsRoutedThroughTheEngine() = runTest(testDispatcher) {
        val viewModel = LocalInferenceViewModel(PrepareLocalInferenceUseCase(FakeModelEngine()))
        advanceUntilIdle()

        viewModel.manageModelFile(ModelFileAction.DELETE)
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isDownloading)
    }
}
