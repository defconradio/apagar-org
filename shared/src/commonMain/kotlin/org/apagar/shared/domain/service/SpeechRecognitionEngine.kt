package org.apagar.shared.domain.service

enum class VoiceLanguage(val code: String) { AUTO("auto"), ES("es"), EN("en") }

data class Dictation(val text: String = "", val language: String = "", val seconds: Int = 0)

/** Temporary picker handle. Only the platform speech decoder may read it. */
interface VoiceFile

/** One foreground recording at a time. Cancelling the caller discards the audio. */
interface SpeechRecognitionEngine {
    /** Microphone preference only. */
    var language: VoiceLanguage
    suspend fun ready(): Boolean
    suspend fun download(progress: (Int) -> Unit)
    suspend fun delete()
    suspend fun record(onUpdate: (Dictation) -> Unit): Dictation
    /** Detect each file independently and replay the buffered opening in the detected language. */
    suspend fun transcribe(file: VoiceFile, onUpdate: (Dictation) -> Unit): Dictation
    fun finish()
}
