package org.apagar.shared

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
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
import org.apagar.shared.domain.service.LlmEngine
import org.apagar.shared.domain.usecase.PrepareLocalInferenceUseCase
import org.apagar.shared.presentation.LocalInferenceSession
import org.apagar.shared.presentation.LocalInferenceViewModel
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import kotlin.test.assertSame

@OptIn(ExperimentalCoroutinesApi::class)
class LocalInferenceSessionTest {

    private val testDispatcher = StandardTestDispatcher()

    private class FakeLlmEngine : LlmEngine {
        var loads = 0
            private set
        var resets = 0
            private set
        var closes = 0
            private set

        override suspend fun support(): DeviceSupport =
            DeviceSupport(EngineAvailability.AVAILABLE, "Listo")

        override suspend fun selectModel(modelId: String) = true

        override suspend fun warmUp() {
            delay(10L)
            loads++
        }

        override suspend fun downloadModel(onProgress: (Float?) -> Unit): DownloadOutcome =
            DownloadOutcome.Completed

        override fun generateStream(prompt: String, tokenBudget: Int): Flow<String> =
            flow { emit("Hola") }

        override fun resetConversation() {
            resets++
        }

        override fun close() {
            closes++
        }
    }

    private fun chatViewModel(session: LocalInferenceSession, account: String?) =
        ViewModelProvider.create(
            session.ownerFor(account),
            viewModelFactory {
                initializer {
                    LocalInferenceViewModel(PrepareLocalInferenceUseCase(lastEngine))
                }
            }
        )[LocalInferenceViewModel::class]

    private lateinit var lastEngine: FakeLlmEngine

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        lastEngine = FakeLlmEngine()
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun nothingLoadsBeforeTheChatViewModelIsRequested() = runTest(testDispatcher) {
        val session = LocalInferenceSession()
        session.ownerFor("demo")
        session.enterChat()
        advanceUntilIdle()
        assertEquals(0, lastEngine.loads)
    }

    @Test
    fun leavingAndReopeningKeepsTheSameWarmedRuntime() = runTest(testDispatcher) {
        val session = LocalInferenceSession()
        session.enterChat()
        val first = chatViewModel(session, "demo")
        advanceUntilIdle()
        assertEquals(1, lastEngine.loads)
        first.clearConversation()
        advanceUntilIdle()
        assertEquals(1, lastEngine.resets)
        session.leaveChat()
        session.enterChat()
        val second = chatViewModel(session, "demo")
        advanceUntilIdle()
        assertSame(first, second)
        assertEquals(1, lastEngine.loads)
    }

    @Test
    fun manualModelChangeTriggersTheNextWarmUp() = runTest(testDispatcher) {
        val session = LocalInferenceSession()
        session.enterChat()
        val viewModel = chatViewModel(session, "demo")
        advanceUntilIdle()
        assertEquals(1, lastEngine.loads)
        viewModel.selectModel("qwen3-0.6b")
        advanceUntilIdle()
        assertEquals(2, lastEngine.loads)
    }

    @Test
    fun trimOnlyReleasesTheRuntimeWhileNoChatIsVisible() = runTest(testDispatcher) {
        val session = LocalInferenceSession()
        session.enterChat()
        val viewModel = chatViewModel(session, "demo")
        advanceUntilIdle()
        session.trimIfHidden()
        advanceUntilIdle()
        assertEquals(0, lastEngine.closes)
        session.leaveChat()
        session.trimIfHidden()
        advanceUntilIdle()
        assertEquals(1, lastEngine.closes)
        val replacement = chatViewModel(session, "demo")
        advanceUntilIdle()
        assertNotSame(viewModel, replacement)
    }

    @Test
    fun accountChangeDiscardsTheOldChatState() = runTest(testDispatcher) {
        val session = LocalInferenceSession()
        session.enterChat()
        val first = chatViewModel(session, "demo")
        advanceUntilIdle()
        first.sendPrompt("hola")
        advanceUntilIdle()
        val second = chatViewModel(session, "other")
        advanceUntilIdle()
        assertNotSame(first, second)
        assertEquals(1, lastEngine.closes)
        assertEquals(emptyList(), second.uiState.value.messages)
    }

    @Test
    fun clearingTheParentStoreClosesTheRetainedRuntime() = runTest(testDispatcher) {
        val parent = androidx.lifecycle.ViewModelStore()
        val session = ViewModelProvider.create(
            parent,
            viewModelFactory { initializer { LocalInferenceSession() } }
        )[LocalInferenceSession::class]
        session.enterChat()
        ViewModelProvider.create(
            session.ownerFor("demo"),
            viewModelFactory {
                initializer {
                    LocalInferenceViewModel(PrepareLocalInferenceUseCase(lastEngine))
                }
            }
        )[LocalInferenceViewModel::class]
        advanceUntilIdle()
        parent.clear()
        advanceUntilIdle()
        assertEquals(1, lastEngine.closes)
    }
}
