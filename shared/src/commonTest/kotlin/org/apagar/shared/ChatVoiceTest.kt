package org.apagar.shared

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.apagar.shared.data.service.TinyTranscript
import org.apagar.shared.domain.model.DeviceSupport
import org.apagar.shared.domain.model.EngineAvailability
import org.apagar.shared.domain.service.Dictation
import org.apagar.shared.domain.service.SpeechRecognitionEngine
import org.apagar.shared.domain.service.VoiceFile
import org.apagar.shared.domain.service.VoiceLanguage
import org.apagar.shared.presentation.ChatVoice
import org.apagar.shared.presentation.LocalInferenceUiState
import org.apagar.shared.presentation.ModelLoadState
import org.apagar.shared.presentation.VoiceAction
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ChatVoiceTest {
    @Test
    fun attachmentIsOnlyAnEditableDraftEvenWhenChatIsReady() = runTest {
        val state = MutableStateFlow(LocalInferenceUiState(prompt = "Summarize:", modelLoad = ModelLoadState.READY))
        val engine = FakeVoice()
        val voice = ChatVoice(this, engine, state) { error("An attachment must never send a prompt") }
        val action = VoiceAction.Transcribe(object : VoiceFile {})
        runCurrent()
        voice.act(action)
        runCurrent()
        assertTrue(state.value.voice?.transcribing == true)
        assertFalse(state.value.canSend)
        voice.act(VoiceAction.SEND)
        runCurrent()
        assertTrue(state.value.isBusy)
        voice.act(VoiceAction.CANCEL)
        runCurrent()
        assertEquals("Summarize:", state.value.prompt)
        assertEquals(VoiceLanguage.AUTO, engine.language)
        voice.act(action)
        runCurrent()
        engine.finish()
        runCurrent()
        assertEquals("Summarize: final", state.value.prompt)
        assertTrue(state.value.canSend)
        assertTrue(state.value.messages.isEmpty())
        assertEquals(VoiceLanguage.AUTO, engine.language)
        assertEquals(VoiceLanguage.AUTO, state.value.voice?.language)
    }

    @Test
    fun importedSpeechDoesNotChangeTheNextMicrophoneLanguage() = runTest {
        val state = MutableStateFlow(LocalInferenceUiState())
        val engine = FakeVoice()
        val voice = ChatVoice(this, engine, state) { error("No automatic send") }
        runCurrent()
        voice.select(VoiceLanguage.ES)
        engine.finalDictation = Dictation("Good morning", "en")
        voice.act(VoiceAction.Transcribe(object : VoiceFile {}))
        runCurrent()
        engine.finish()
        runCurrent()
        assertEquals("Good morning", state.value.prompt)
        assertEquals(VoiceLanguage.ES, state.value.voice?.language)
        voice.act(VoiceAction.RECORD)
        runCurrent()
        assertEquals(VoiceLanguage.ES, engine.lastRecordingLanguage)
        voice.act(VoiceAction.CANCEL)
    }

    @Test
    fun liveCorrectionsReplacePartialWordsWithoutRepeatingCommittedText() {
        val transcript = TinyTranscript()
        transcript.accept("""[{"type":"commit","words":[{"text":"Hola."}]}]""")
        val first = """[{"type":"partial","open":[{"text":"Pago"}],"tail":[{"text":"5"}]}]"""
        assertEquals("Hola. Pago 5", transcript.accept(first))
        val corrected = """[{"type":"commit","words":[{"text":"Pago"},{"text":"50"},{"text":".","join":true}]}]"""
        assertEquals("Hola. Pago 50.", transcript.accept(corrected))
        assertEquals("Hola. Pago 50.", transcript.accept("[]"))
    }

    @Test
    fun cancellationPreservesDraftAndMissingModelKeepsFinalTextEditable() = runTest {
        val state = MutableStateFlow(LocalInferenceUiState(prompt = "My draft"))
        val voice = ChatVoice(this, FakeVoice(), state) { error("No model available") }
        runCurrent()
        voice.act(VoiceAction.RECORD)
        runCurrent()
        assertTrue(state.value.isBusy)
        assertEquals("partial", state.value.voice?.preview?.text)
        voice.act(VoiceAction.CANCEL)
        runCurrent()
        assertEquals("My draft", state.value.prompt)
        assertEquals(VoiceLanguage.AUTO, state.value.voice?.language)
        assertFalse(state.value.isBusy)
        voice.act(VoiceAction.RECORD)
        runCurrent()
        voice.act(VoiceAction.SEND)
        runCurrent()
        assertEquals("My draft final", state.value.prompt)
        assertTrue(state.value.messages.isEmpty())
        assertFalse(state.value.isBusy)
    }

    @Test
    fun remembersTheFirstLanguageUntilAnExplicitChangeOrRedetection() = runTest {
        val engine = FakeVoice()
        val state = MutableStateFlow(LocalInferenceUiState())
        val voice = ChatVoice(this, engine, state) { error("No model available") }
        runCurrent()
        fun dictate() {
            voice.act(VoiceAction.RECORD)
            runCurrent()
            voice.act(VoiceAction.SEND)
            runCurrent()
        }

        engine.finalDictation = Dictation("", "en")
        dictate()
        assertEquals(VoiceLanguage.AUTO, engine.language)
        engine.finalDictation = Dictation("Tentative")
        dictate()
        assertEquals("Tentative", state.value.prompt)
        assertEquals(VoiceLanguage.AUTO, engine.language)
        engine.finalDictation = Dictation("Hola", "es")
        dictate()
        assertEquals(VoiceLanguage.ES, state.value.voice?.language)
        dictate()
        assertEquals(VoiceLanguage.ES, engine.lastRecordingLanguage)
        voice.select(VoiceLanguage.EN)
        dictate()
        assertEquals(VoiceLanguage.EN, engine.lastRecordingLanguage)
        assertEquals(VoiceLanguage.EN, state.value.voice?.language)
        voice.select(VoiceLanguage.AUTO)
        engine.finalDictation = Dictation("Hello", "en")
        dictate()
        assertEquals(VoiceLanguage.AUTO, engine.lastRecordingLanguage)
        assertEquals(VoiceLanguage.EN, state.value.voice?.language)
    }

    @Test
    fun sendFinalizesAndSubmitsOnceAfterReleasingTheMicrophone() = runTest {
        val support = DeviceSupport(EngineAvailability.AVAILABLE, "Ready")
        val state = MutableStateFlow(
            LocalInferenceUiState(support = support, prompt = "Typed", modelLoad = ModelLoadState.READY),
        )
        val sent = mutableListOf<String>()
        val voice = ChatVoice(this, FakeVoice(), state) {
            assertFalse(state.value.isBusy)
            sent.add(state.value.prompt)
        }
        runCurrent()
        voice.act(VoiceAction.RECORD)
        runCurrent()
        voice.act(VoiceAction.SEND)
        voice.act(VoiceAction.SEND)
        runCurrent()
        assertEquals(listOf("Typed final"), sent)
    }

    private class FakeVoice : SpeechRecognitionEngine {
        private var result = CompletableDeferred<Dictation>()
        var finalDictation = Dictation("final", "es")
        var lastRecordingLanguage = VoiceLanguage.AUTO
        override var language = VoiceLanguage.AUTO
        override suspend fun ready() = true
        override suspend fun download(progress: (Int) -> Unit) = Unit
        override suspend fun delete() = Unit
        override suspend fun transcribe(file: VoiceFile, onUpdate: (Dictation) -> Unit): Dictation {
            result = CompletableDeferred()
            onUpdate(Dictation("file preview", "es"))
            return result.await()
        }
        override suspend fun record(onUpdate: (Dictation) -> Unit): Dictation {
            result = CompletableDeferred()
            lastRecordingLanguage = language
            onUpdate(Dictation("partial", "es"))
            return result.await()
        }
        override fun finish() {
            result.complete(finalDictation)
        }
    }
}
