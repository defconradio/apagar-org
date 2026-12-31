@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package org.apagar.shared.data.service

import kotlinx.browser.localStorage
import kotlinx.coroutines.channels.Channel
import kotlinx.serialization.json.Json
import org.apagar.shared.domain.service.Dictation
import org.apagar.shared.domain.service.SpeechRecognitionEngine
import org.apagar.shared.domain.service.VoiceFile
import org.apagar.shared.domain.service.VoiceLanguage
import kotlin.js.JsAny
import kotlin.js.js

private const val LANGUAGE = "apagar.voice.language"

internal class BrowserVoiceFile(val file: JsAny) : VoiceFile

private external interface VoiceSession : JsAny {
    fun stop()
    fun close()
}

private external interface VoiceEvent : JsAny {
    val done: Boolean
    val failed: Boolean
    val ready: Boolean
    val progress: Int?
    val seconds: Int?
    val lang: String?
    val events: String?
}

@Suppress("UnusedParameter")
private fun voiceAssets(base: String, hashes: String): JsAny = js("({base, hashes: JSON.parse(hashes)})")

private val assets = voiceAssets(VoiceFiles.BASE, Json.encodeToString(VoiceFiles.hashes))

@Suppress("UnusedParameter")
private fun startVoice(
    command: String,
    language: String,
    files: JsAny,
    file: JsAny?,
    reply: (VoiceEvent) -> Unit,
): VoiceSession = js("globalThis.apagarVoice(command, language, files.base, files.hashes, reply, file)")

internal class BrowserSpeechEngine : SpeechRecognitionEngine {
    private var active: VoiceSession? = null
    override var language = VoiceLanguage.entries.firstOrNull {
        it.code == runCatching { localStorage.getItem(LANGUAGE) }.getOrNull()
    } ?: VoiceLanguage.AUTO
        set(value) {
            field = value
            runCatching { localStorage.setItem(LANGUAGE, value.code) }
        }

    override suspend fun ready() = run("check") {}.ready
    override suspend fun download(progress: (Int) -> Unit) {
        check(run("download") { it.progress?.let(progress) }.ready)
    }
    override suspend fun delete() {
        run("delete") {}
    }

    override fun finish() {
        active?.stop()
    }

    override suspend fun record(onUpdate: (Dictation) -> Unit): Dictation = recognize(null, onUpdate)

    override suspend fun transcribe(file: VoiceFile, onUpdate: (Dictation) -> Unit): Dictation =
        recognize((file as BrowserVoiceFile).file, onUpdate)

    private suspend fun recognize(file: JsAny?, onUpdate: (Dictation) -> Unit): Dictation {
        val transcript = TinyTranscript()
        var preview = Dictation()
        run(if (file == null) "record" else "transcribe", file) { reply ->
            preview = Dictation(
                reply.events?.let(transcript::accept) ?: preview.text,
                reply.lang ?: preview.language,
                reply.seconds ?: preview.seconds,
            )
            onUpdate(preview)
        }
        return preview
    }

    private suspend fun run(command: String, file: JsAny? = null, update: (VoiceEvent) -> Unit): VoiceEvent {
        val events = Channel<VoiceEvent>(Channel.UNLIMITED)
        val sessionLanguage = if (command == "record") language else VoiceLanguage.AUTO
        val session = startVoice(command, sessionLanguage.code, assets, file) {
            events.trySend(it)
        }
        active = session
        try {
            while (true) {
                val event = events.receive()
                check(!event.failed)
                update(event)
                if (event.done) return event
            }
        } finally {
            events.close()
            session.close()
            active = null
        }
    }
}
