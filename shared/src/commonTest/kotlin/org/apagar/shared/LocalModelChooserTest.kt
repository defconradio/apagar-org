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
import org.apagar.shared.data.service.StubLlmEngine
import org.apagar.shared.domain.model.DeviceSupport
import org.apagar.shared.domain.model.DownloadOutcome
import org.apagar.shared.domain.model.EngineAvailability
import org.apagar.shared.domain.model.InferenceBackend
import org.apagar.shared.domain.model.InferenceUnavailableReason
import org.apagar.shared.domain.model.LocalModelCatalogue
import org.apagar.shared.domain.model.LocalModelChooser
import org.apagar.shared.domain.model.LocalModelMenu
import org.apagar.shared.domain.model.ModelChoice
import org.apagar.shared.domain.model.PlatformModel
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
class LocalModelChooserTest {

    private val testDispatcher = StandardTestDispatcher()

    /** An engine that offers a choice of models and remembers what was selected. */
    private class FakeModelEngine(
        private val choices: List<ModelChoice> = LocalModelChooser.choices(DEVICE_MEMORY),
        private var effective: String? = null,
        private val accepts: Boolean = true,
        private val downloadedBytes: Long? = null,
        private val canDownload: Boolean = false,
    ) : LlmEngine {
        var deleteCalls = 0
            private set
        val warmedModels = mutableListOf<String?>()

        override suspend fun warmUp(): Boolean {
            warmedModels.add(effective)
            return true
        }

        override suspend fun deleteModel(): DownloadOutcome {
            deleteCalls++
            return DownloadOutcome.Completed
        }

        override suspend fun support(): DeviceSupport = DeviceSupport(
            availability = if (downloadedBytes != null) {
                EngineAvailability.AVAILABLE
            } else {
                EngineAvailability.DOWNLOADABLE
            },
            summary = "Listo",
            canDownload = canDownload,
            backend = InferenceBackend.GEMMA_LITERT,
        )

        override suspend fun downloadModel(onProgress: (Float?) -> Unit): DownloadOutcome =
            DownloadOutcome.Completed

        override suspend fun modelMenu(): LocalModelMenu = LocalModelMenu(
            choices = choices,
            effectiveId = effective,
            effectiveModelBytes = downloadedBytes,
        )

        override suspend fun selectModel(modelId: String): Boolean {
            val known = choices.any { it.id == modelId }
            if (accepts && known) effective = modelId
            return accepts && known
        }

        override fun generateStream(prompt: String, tokenBudget: Int): Flow<String> = flow {
            emit("Respuesta")
        }

        private companion object {
            const val DEVICE_MEMORY = 12L * 1024 * 1024 * 1024
        }
    }

    /** An engine whose only model is the platform's, with the platform reporting [availability]. */
    private class FakePlatformEngine(private val availability: EngineAvailability) : LlmEngine {
        override suspend fun support(): DeviceSupport = when (availability) {
            EngineAvailability.AVAILABLE ->
                DeviceSupport(availability, "Gemini Nano disponible", backend = InferenceBackend.GEMINI_NANO)

            else -> DeviceSupport(
                availability = EngineAvailability.UNAVAILABLE,
                summary = "Este dispositivo no tiene el servicio AICore.",
                reason = InferenceUnavailableReason.RUNTIME_MISSING,
                backend = InferenceBackend.GEMINI_NANO,
            )
        }

        override suspend fun downloadModel(onProgress: (Float?) -> Unit): DownloadOutcome =
            DownloadOutcome.NotAvailable

        override suspend fun modelMenu(): LocalModelMenu = LocalModelChooser.platformMenu(support())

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
    fun theChooserListsEveryCatalogueModel() = runTest(testDispatcher) {
        val viewModel = LocalInferenceViewModel(PrepareLocalInferenceUseCase(FakeModelEngine()))
        advanceUntilIdle()

        val ids = viewModel.uiState.value.modelMenu.choices.map { it.id }
        assertEquals(LocalModelCatalogue.all.map { it.id }, ids)
    }

    @Test
    fun aModelThatDoesNotFitTheDeviceIsListedButDisabled() {
        val choices = LocalModelChooser.choices(deviceMemoryBytes = 4L * 1024 * 1024 * 1024)

        // The 2.4 GB model needs 10 GB of RAM. It must still be listed — hiding it would leave the
        // user unable to tell a missing model from a broken app — but it must not be selectable.
        val gemma = choices.single { it.id == LocalModelCatalogue.GEMMA_4_E2B.id }
        assertFalse(gemma.enabled)
        assertTrue(assertNotNull(gemma.blockedReason).contains("10 GB"))

        val qwen = choices.single { it.id == LocalModelCatalogue.QWEN3_0_6B.id }
        assertTrue(qwen.enabled)
        assertNull(qwen.blockedReason)
    }

    @Test
    fun unsupportedNativeTargetsExplainEveryModelWithoutOfferingDownloads() = runTest(testDispatcher) {
        val engine = StubLlmEngine()
        val menu = engine.modelMenu()
        assertNull(menu.effectiveId)
        assertFalse(engine.support().canDownload)
        assertEquals(listOf(PlatformModel.ID) + LocalModelCatalogue.all.map { it.id }, menu.choices.map { it.id })
        assertTrue(menu.choices.all { !it.enabled && !it.blockedReason.isNullOrBlank() })
    }

    @Test
    fun anUnknownDeviceMemoryOffersEveryModel() {
        val choices = LocalModelChooser.choices(deviceMemoryBytes = 0L)

        // Zero means "unknown", so nothing is refused on a reading the device never gave.
        assertTrue(choices.all { it.enabled })
    }

    @Test
    fun geminiNanoIsShownDisabledWhenAicoreIsMissing() = runTest(testDispatcher) {
        val engine = FakePlatformEngine(EngineAvailability.UNAVAILABLE)
        val viewModel = LocalInferenceViewModel(PrepareLocalInferenceUseCase(engine))
        advanceUntilIdle()

        val nano = viewModel.uiState.value.modelMenu.choices.single()
        assertEquals(PlatformModel.ID, nano.id)
        assertEquals(PlatformModel.DISPLAY_NAME, nano.displayName)
        assertFalse(nano.enabled)
        // The reason names the missing piece, so the user is not left guessing.
        assertTrue(nano.blockedReason!!.contains("AICore"), nano.blockedReason)
    }

    @Test
    fun geminiNanoIsSelectableAndEffectiveWhenAicoreIsPresent() = runTest(testDispatcher) {
        val engine = FakePlatformEngine(EngineAvailability.AVAILABLE)
        val viewModel = LocalInferenceViewModel(PrepareLocalInferenceUseCase(engine))
        advanceUntilIdle()

        val menu = viewModel.uiState.value.modelMenu
        assertTrue(menu.choices.single().enabled)
        assertEquals(PlatformModel.ID, menu.effectiveId)
        assertEquals(PlatformModel.DISPLAY_NAME, viewModel.uiState.value.activeModelName)
    }

    @Test
    fun choosingAModelPinsItAndNamesItInTheBubbles() = runTest(testDispatcher) {
        val engine = FakeModelEngine()
        val viewModel = LocalInferenceViewModel(PrepareLocalInferenceUseCase(engine))
        advanceUntilIdle()

        viewModel.selectModel("qwen3-0.6b")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals("qwen3-0.6b", state.modelMenu.effectiveId)
        assertEquals("Qwen3 0.6B", state.activeModelName)
    }

    @Test
    fun theBubbleNamesTheModelThatAnswered() = runTest(testDispatcher) {
        val engine = FakeModelEngine(downloadedBytes = 2_366_900_000L)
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
        val engine = FakeModelEngine(accepts = false)
        val viewModel = LocalInferenceViewModel(PrepareLocalInferenceUseCase(engine))
        advanceUntilIdle()

        viewModel.selectModel("qwen3-0.6b")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertNotNull(state.notice)
        assertNull(state.modelMenu.effectiveId)
    }

    @Test
    fun aDownloadedModelIsOfferedForDeletionNotDownload() = runTest(testDispatcher) {
        val engine = FakeModelEngine(
            effective = "qwen3-0.6b",
            downloadedBytes = 613_630_000L,
        )
        val viewModel = LocalInferenceViewModel(PrepareLocalInferenceUseCase(engine))
        advanceUntilIdle()

        // The model is on disk, so the only useful action is to give the space back. Offering a
        // download for a file that is already there would be a dead button.
        val menu = viewModel.uiState.value.modelMenu
        assertNotNull(menu.effectiveModelBytes)
        assertFalse(viewModel.uiState.value.support.canDownload)
    }

    @Test
    fun installedPlatformModelNeedsNoDownloadAndCannotBeDeleted() = runTest(testDispatcher) {
        val engine = FakePlatformEngine(EngineAvailability.AVAILABLE)
        val viewModel = LocalInferenceViewModel(PrepareLocalInferenceUseCase(engine))
        advanceUntilIdle()

        val choice = viewModel.uiState.value.modelMenu.choices.single()
        // Nano lives in the system service; there is no file for the app to fetch or delete.
        assertFalse(choice.isAppOwned)
        assertNull(viewModel.uiState.value.modelMenu.effectiveModelBytes)
    }

    @Test
    fun deletingTheModelFileIsRoutedThroughTheEngine() = runTest(testDispatcher) {
        val engine = FakeModelEngine(effective = "qwen3-0.6b", downloadedBytes = 613_630_000L)
        val viewModel = LocalInferenceViewModel(PrepareLocalInferenceUseCase(engine))
        advanceUntilIdle()

        viewModel.manageModelFile(ModelFileAction.DELETE)
        advanceUntilIdle()

        assertEquals(1, engine.deleteCalls)
        assertFalse(viewModel.uiState.value.isDownloading)
    }

    @Test
    fun aPreviouslySavedQwenChoiceOpensOnAGoogleModel() = runTest(testDispatcher) {
        val engine = FakeModelEngine(effective = "qwen3-0.6b")
        val viewModel = LocalInferenceViewModel(PrepareLocalInferenceUseCase(engine))
        advanceUntilIdle()

        assertEquals(LocalModelCatalogue.GEMMA_3_270M.id, viewModel.uiState.value.modelMenu.effectiveId)
    }

    @Test
    fun openingChatWarmsOnlyGemma3EvenAfterUsingMedGemma() = runTest(testDispatcher) {
        val gemma = LocalModelCatalogue.GEMMA_3_270M.id
        val medical = LocalModelCatalogue.MEDGEMMA_2_E4B.id
        val engine = FakeModelEngine(effective = medical, downloadedBytes = 345_000_000L)
        val viewModel = LocalInferenceViewModel(PrepareLocalInferenceUseCase(engine))
        advanceUntilIdle()
        assertEquals(listOf<String?>(gemma), engine.warmedModels)

        viewModel.selectModel(medical)
        advanceUntilIdle()
        assertEquals(medical, viewModel.uiState.value.modelMenu.effectiveId)
        val reopened = LocalInferenceViewModel(PrepareLocalInferenceUseCase(engine))
        advanceUntilIdle()
        assertEquals(gemma, reopened.uiState.value.modelMenu.effectiveId)
        assertEquals(listOf<String?>(gemma, medical, gemma), engine.warmedModels)
    }

    @Test
    fun aManualQwenChoiceSurvivesARefresh() = runTest(testDispatcher) {
        val engine = FakeModelEngine()
        val viewModel = LocalInferenceViewModel(PrepareLocalInferenceUseCase(engine))
        advanceUntilIdle()

        viewModel.selectModel("qwen3-0.6b")
        advanceUntilIdle()
        viewModel.refreshSupport()
        advanceUntilIdle()

        assertEquals("qwen3-0.6b", viewModel.uiState.value.modelMenu.effectiveId)
    }

    @Test
    fun reopeningChatDoesNotRestoreDownloadedQwen() = runTest(testDispatcher) {
        val engine = FakeModelEngine(downloadedBytes = 613_630_000L)
        val first = LocalInferenceViewModel(PrepareLocalInferenceUseCase(engine))
        advanceUntilIdle()

        first.selectModel("qwen3-0.6b")
        advanceUntilIdle()
        assertEquals("qwen3-0.6b", first.uiState.value.modelMenu.effectiveId)

        val reopened = LocalInferenceViewModel(PrepareLocalInferenceUseCase(engine))
        advanceUntilIdle()

        assertEquals(LocalModelCatalogue.GEMMA_3_270M.id, reopened.uiState.value.modelMenu.effectiveId)
    }
}
