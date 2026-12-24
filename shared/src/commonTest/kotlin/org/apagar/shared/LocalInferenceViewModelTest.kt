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
import org.apagar.shared.domain.service.LlmEngine
import org.apagar.shared.domain.usecase.PrepareLocalInferenceUseCase
import org.apagar.shared.presentation.ChatRole
import org.apagar.shared.presentation.LocalInferenceViewModel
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
        private val support: DeviceSupport = DeviceSupport(EngineAvailability.AVAILABLE, "Listo"),
        private val chunks: List<String> = listOf("Hola", "Hola mundo"),
        private val delayMs: Long = 0L,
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

        override suspend fun downloadModel(onProgress: (Float?) -> Unit): DownloadOutcome =
            DownloadOutcome.Completed

        override fun generateStream(prompt: String, tokenBudget: Int): Flow<String> = flow {
            chunks.forEach { chunk ->
                if (delayMs > 0L) delay(delayMs)
                emit(chunk)
            }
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
