package org.apagar.shared

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.apagar.shared.domain.model.DeviceSupport
import org.apagar.shared.domain.model.DownloadOutcome
import org.apagar.shared.domain.model.EngineAvailability
import org.apagar.shared.domain.service.Dictation
import org.apagar.shared.domain.service.LlmEngine
import org.apagar.shared.domain.service.SpeechRecognitionEngine
import org.apagar.shared.domain.service.VoiceLanguage
import org.apagar.shared.domain.usecase.PrepareLocalInferenceUseCase
import org.apagar.shared.presentation.ChatRole
import org.apagar.shared.presentation.LocalInferenceViewModel
import org.apagar.shared.presentation.ModelFileAction
import org.apagar.shared.presentation.VoiceAction
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class LocalInferenceViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private class FakeLlmEngine(
        private var support: DeviceSupport = DeviceSupport(EngineAvailability.AVAILABLE, "Listo"),
        private val chunks: List<String> = listOf("Hola", "Hola mundo"),
        private val delayMs: Long = 0L,
        private val download: DownloadOutcome = DownloadOutcome.Completed,
    ) : LlmEngine {
        var resetCalls = 0
            private set
        var loads = 0
            private set

        override fun resetConversation() {
            resetCalls++
        }

        override suspend fun support(): DeviceSupport = support

        override suspend fun selectModel(modelId: String) = true

        override suspend fun warmUp() {
            delay(600L)
            loads++
        }

        override suspend fun downloadModel(onProgress: (Float?) -> Unit): DownloadOutcome {
            delay(delayMs)
            if (download == DownloadOutcome.Completed) support = DeviceSupport(EngineAvailability.AVAILABLE, "Listo")
            return download
        }

        override fun generateStream(prompt: String, tokenBudget: Int): Flow<String> = flow {
            chunks.forEach { chunk ->
                if (delayMs > 0L) delay(delayMs)
                emit(chunk)
            }
        }
    }

    private class TestSpeech(private var installed: Boolean = false) : SpeechRecognitionEngine {
        var downloads = 0
        override var language = VoiceLanguage.AUTO
        override suspend fun ready() = installed
        override suspend fun download(progress: (Int) -> Unit) {
            downloads++
            installed = true
        }
        override suspend fun delete() = Unit
        override suspend fun record(onUpdate: (Dictation) -> Unit): Dictation = error("Unexpected microphone request")
        override fun finish() = Unit
    }

    private val downloadable = DeviceSupport(EngineAvailability.DOWNLOADABLE, "Descarga", canDownload = true)

    @Test
    fun composerAndSettingsShareLanguageWithoutStartingTheMicrophoneOrChangingTheDraft() = runTest(testDispatcher) {
        val speech = TestSpeech(installed = true)
        val vm = LocalInferenceViewModel(PrepareLocalInferenceUseCase(FakeLlmEngine(downloadable)), speech)
        advanceUntilIdle()
        vm.updatePrompt("draft")
        vm.selectVoiceLanguage(VoiceLanguage.ES)
        assertEquals(VoiceLanguage.ES, speech.language)
        assertEquals(VoiceLanguage.ES, vm.uiState.value.voice?.language)
        vm.saveSettings("", null, VoiceLanguage.EN)
        assertEquals(VoiceLanguage.EN, vm.uiState.value.voice?.language)
        vm.selectVoiceLanguage(VoiceLanguage.AUTO)
        assertEquals(VoiceLanguage.AUTO, speech.language)
        assertEquals("draft", vm.uiState.value.prompt)
        assertFalse(vm.uiState.value.isBusy)
    }

    @Test
    fun optInDownloadsVoiceOnlyAfterTheChatModelCompletes() = runTest(testDispatcher) {
        val speech = TestSpeech()
        val model = FakeLlmEngine(downloadable, delayMs = 500)
        val vm = LocalInferenceViewModel(PrepareLocalInferenceUseCase(model), speech)
        advanceUntilIdle()
        vm.manageModelFile(ModelFileAction.DOWNLOAD, includeVoice = true)
        runCurrent()
        assertTrue(vm.uiState.value.isDownloading)
        assertEquals(0, speech.downloads)
        advanceUntilIdle()
        assertEquals(1, speech.downloads)
        assertTrue(vm.uiState.value.canChat)
        assertTrue(vm.uiState.value.voice?.ready == true)
    }

    @Test
    fun skipsVoiceWhenUncheckedAlreadyInstalledOrChatDownloadFailed() = runTest(testDispatcher) {
        suspend fun checkSkipped(include: Boolean, ready: Boolean, result: DownloadOutcome) {
            val speech = TestSpeech(ready)
            val model = FakeLlmEngine(downloadable, download = result)
            val vm = LocalInferenceViewModel(PrepareLocalInferenceUseCase(model), speech)
            advanceUntilIdle()
            vm.manageModelFile(ModelFileAction.DOWNLOAD, includeVoice = include)
            advanceUntilIdle()
            assertEquals(0, speech.downloads)
        }
        checkSkipped(false, false, DownloadOutcome.Completed)
        checkSkipped(true, true, DownloadOutcome.Completed)
        checkSkipped(true, false, DownloadOutcome.Failed("failed"))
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
    fun sendPromptAppendsUserAndStreamsAssistantReply() = runTest(testDispatcher) {
        val viewModel = LocalInferenceViewModel(PrepareLocalInferenceUseCase(FakeLlmEngine()))
        advanceUntilIdle()

        viewModel.updatePrompt("  Hola Nano  ")
        viewModel.sendPrompt()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals("", state.prompt)
        assertFalse(state.isRunning)
        assertNull(state.notice)
        assertEquals(2, state.messages.size)
        assertEquals(ChatRole.USER, state.messages[0].role)
        assertEquals("Hola Nano", state.messages[0].text)
        assertEquals(ChatRole.ASSISTANT, state.messages[1].role)
        assertEquals("Hola mundo", state.messages[1].text)
        assertFalse(state.messages[1].isStreaming)
    }

    @Test
    fun overBudgetPromptRestoresInputAndRemovesEmptyAssistantBubble() = runTest(testDispatcher) {
        val viewModel = LocalInferenceViewModel(PrepareLocalInferenceUseCase(FakeLlmEngine()))
        advanceUntilIdle()

        val oversized = "x".repeat(16_004)
        viewModel.sendPrompt(oversized)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isRunning)
        assertEquals(oversized, state.prompt)
        assertNotNull(state.notice)
        assertEquals(1, state.messages.size)
        assertEquals(ChatRole.USER, state.messages.single().role)
    }

    @Test
    fun preparingModelBlocksTypingDictationAndSendingWithoutLosingTheDraft() = runTest(testDispatcher) {
        val vm = LocalInferenceViewModel(PrepareLocalInferenceUseCase(FakeLlmEngine()), TestSpeech(installed = true))
        advanceUntilIdle()
        vm.updatePrompt("draft")
        vm.selectModel("another")
        runCurrent()
        assertTrue(vm.uiState.value.isPreparing)
        assertFalse(vm.uiState.value.canSend)
        vm.updatePrompt("ignored")
        vm.voiceAction(VoiceAction.RECORD)
        vm.sendPrompt()
        runCurrent()
        assertNull(vm.uiState.value.notice)
        assertTrue(vm.uiState.value.messages.isEmpty())
        assertEquals("draft", vm.uiState.value.prompt)

        advanceUntilIdle()
        assertTrue(vm.uiState.value.canSend)
        vm.updatePrompt("edited")
        vm.sendPrompt()
        advanceUntilIdle()
        assertEquals("edited", vm.uiState.value.messages.first().text)
    }

    @Test
    fun selectingAnotherModelCancelsPendingPreparation() = runTest(testDispatcher) {
        val engine = FakeLlmEngine()
        val viewModel = LocalInferenceViewModel(PrepareLocalInferenceUseCase(engine))
        runCurrent()

        // The warm-up delay acts as a debounce: switching before it expires must cancel the load
        // instead of paying for a model the user already left.
        advanceTimeBy(100L)
        viewModel.selectModel("another")
        advanceUntilIdle()

        assertEquals(1, engine.loads)
        assertFalse(viewModel.uiState.value.isSwitching)
        assertFalse(viewModel.uiState.value.isPreparing)
    }

    @Test
    fun stopCancelsInFlightGenerationAndKeepsPartialText() = runTest(testDispatcher) {
        val engine = FakeLlmEngine(chunks = listOf("Parcial", "Completo"), delayMs = 500L)
        val viewModel = LocalInferenceViewModel(PrepareLocalInferenceUseCase(engine))
        advanceUntilIdle()

        viewModel.sendPrompt("Pregunta")
        runCurrent()
        assertTrue(viewModel.uiState.value.isRunning)

        advanceTimeBy(500L)
        runCurrent()
        viewModel.stop()

        val state = viewModel.uiState.value
        assertFalse(state.isRunning)
        assertEquals(2, state.messages.size)
        assertEquals("Parcial", state.messages[1].text)
        assertFalse(state.messages[1].isStreaming)
    }

    @Test
    fun clearConversationResetsMessagesAndNotice() = runTest(testDispatcher) {
        val engine = FakeLlmEngine()
        val viewModel = LocalInferenceViewModel(PrepareLocalInferenceUseCase(engine))
        advanceUntilIdle()

        viewModel.sendPrompt("Hola")
        advanceUntilIdle()
        assertEquals(2, viewModel.uiState.value.messages.size)

        viewModel.clearConversation()
        assertEquals(1, engine.resetCalls)

        val state = viewModel.uiState.value
        assertTrue(state.messages.isEmpty())
        assertFalse(state.isRunning)
        assertNull(state.notice)
    }
}
