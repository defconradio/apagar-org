package org.apagar.shared.data.service

import android.Manifest
import android.content.ContentResolver
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import java.io.File
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.apagar.shared.domain.model.DownloadOutcome
import org.apagar.shared.domain.service.Dictation
import org.apagar.shared.domain.service.SpeechRecognitionEngine
import org.apagar.shared.domain.service.VoiceFile
import org.apagar.shared.domain.service.VoiceLanguage

internal const val SAMPLE_RATE = 16_000
internal const val BLOCK = SAMPLE_RATE / 10
private const val DETECTION_STEP = SAMPLE_RATE / 2
private const val FIRST_CHECK = SAMPLE_RATE + DETECTION_STEP
private const val FILE_WINDOW = SAMPLE_RATE * 3
private const val MIC_WINDOW = SAMPLE_RATE * 4 + DETECTION_STEP
private const val CONFIDENT = 0.7f
private const val MIN_CANDIDATE = 0.05f
private const val PCM_SCALE = 32768f
private const val CAPTURE_BUFFER_BYTES = BLOCK * 4
private const val PERCENT = 100
private const val LANGUAGE = "voice_language"

private object TinyNative {
    external fun openDetector(lid: ByteArray, vad: ByteArray): Long
    external fun detect(handle: Long, pcm: FloatArray, size: Int, confidence: FloatArray): String?
    external fun closeDetector(handle: Long)
    external fun open(model: String, vad: String, english: Boolean): Long
    external fun push(handle: Long, pcm: FloatArray?, size: Int): ByteArray?
    external fun close(handle: Long)
}

internal class AndroidSpeechEngine(private val context: Context) : SpeechRecognitionEngine {
    private val files = File(context.noBackupFilesDir, "tinyasr-v1")
    private val prefs = context.getSharedPreferences("local_ai", Context.MODE_PRIVATE)
    override var language: VoiceLanguage
        get() = VoiceLanguage.entries.firstOrNull { it.code == prefs.getString(LANGUAGE, null) } ?: VoiceLanguage.AUTO
        set(value) = prefs.edit().putString(LANGUAGE, value.code).apply()

    @Volatile private var stopping = false

    override suspend fun ready() = withContext(Dispatchers.IO) {
        VoiceFiles.hashes.keys.all { File(files, it).length() > 0 }
    }

    override suspend fun download(progress: (Int) -> Unit) = withContext(Dispatchers.IO) {
        check(files.isDirectory || files.mkdirs())
        val count = VoiceFiles.hashes.size
        VoiceFiles.hashes.entries.forEachIndexed { index, (name, hash) ->
            val target = File(files, name)
            if (target.length() > 0) return@forEachIndexed
            val archive = File(files, "$name.gz")
            val result = ModelDownloader.download(VoiceFiles.BASE + archive.name, archive) { fraction ->
                ensureActive()
                progress(((index + (fraction ?: 0f)) * PERCENT / count).toInt())
            }
            check(result == DownloadOutcome.Completed)
            unpack(archive, target, hash)
        }
    }

    private suspend fun unpack(archive: File, target: File, hash: String) {
        val temp = File(files, "${target.name}.tmp")
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            val source = DigestInputStream(archive.inputStream().buffered(), digest)
            source.use {
                GZIPInputStream(it).use { gzip -> inflate(gzip, temp) }
            }
            currentCoroutineContext().ensureActive()
            check(digest.digest().toHexString() == hash && temp.renameTo(target))
        } finally {
            archive.delete()
            temp.delete()
        }
    }

    private fun inflate(input: GZIPInputStream, file: File) {
        file.outputStream().use { input.copyTo(it) }
    }

    override suspend fun delete() = withContext(Dispatchers.IO) {
        check(!files.exists() || files.deleteRecursively())
    }

    override fun finish() {
        stopping = true
    }

    override suspend fun record(onUpdate: (Dictation) -> Unit): Dictation {
        stopping = false
        return recognize(language, fromFile = false) { decoder ->
            val queue = Channel<FloatArray>(capacity = 100)
            // Keep reading the microphone while the decoder opens the selected language model.
            val capture = launch { capture(queue) }
            try {
                for (block in queue) {
                    ensureActive()
                    onUpdate(decoder.accept(block))
                }
                decoder.accept(null)
            } finally {
                capture.cancel()
            }
        }
    }

    override suspend fun transcribe(file: VoiceFile, onUpdate: (Dictation) -> Unit): Dictation =
        recognize(VoiceLanguage.AUTO, fromFile = true) { decoder ->
            val uri = (file as AndroidVoiceFile).uri
            require(uri.scheme == ContentResolver.SCHEME_CONTENT)
            checkNotNull(context.contentResolver.openAssetFileDescriptor(uri, "r")).use { source ->
                decodeAudioTrack(source) { block ->
                    ensureActive()
                    onUpdate(decoder.accept(block))
                }
            }
            decoder.accept(null)
        }

    private suspend fun recognize(
        sessionLanguage: VoiceLanguage,
        fromFile: Boolean,
        run: suspend CoroutineScope.(VoiceDecoder) -> Dictation,
    ) = withContext(Dispatchers.IO) {
        try {
            System.loadLibrary("tinyasr")
        } catch (missing: UnsatisfiedLinkError) {
            throw IllegalStateException("TinyASR ABI", missing)
        }
        val decoder = VoiceDecoder(files, sessionLanguage, fromFile)
        try {
            run(decoder)
        } finally {
            decoder.close()
        }
    }

    private suspend fun capture(queue: Channel<FloatArray>) {
        check(context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
        val mono = AudioFormat.CHANNEL_IN_MONO
        val format = AudioFormat.ENCODING_PCM_16BIT
        val min = AudioRecord.getMinBufferSize(SAMPLE_RATE, mono, format)
        check(min > 0)
        val bufferSize = maxOf(min, CAPTURE_BUFFER_BYTES)
        val mic = AudioRecord(MediaRecorder.AudioSource.MIC, SAMPLE_RATE, mono, format, bufferSize)
        try {
            mic.startRecording()
            check(mic.recordingState == AudioRecord.RECORDSTATE_RECORDING)
            val buffer = ShortArray(BLOCK)
            while (!stopping && currentCoroutineContext().isActive) {
                val size = mic.read(buffer, 0, BLOCK)
                check(size > 0)
                queue.send(FloatArray(size) { buffer[it] / PCM_SCALE })
            }
        } finally {
            mic.release()
            queue.close()
        }
    }
}

internal class MicLanguageDecision {
    private var candidate = ""
    var remember = false
        private set

    fun confirmed(guess: String, confidence: Float): Boolean {
        val matches = guess.isNotEmpty() && guess == candidate && confidence >= MIN_CANDIDATE
        candidate = if (confidence >= MIN_CANDIDATE) guess else ""
        remember = matches && confidence >= CONFIDENT
        return matches
    }
}

private class VoiceDecoder(private val files: File, language: VoiceLanguage, fromFile: Boolean) {
    private val transcript = TinyTranscript()
    private val mic = if (!fromFile && language == VoiceLanguage.AUTO) MicLanguageDecision() else null
    private val window = if (fromFile) FILE_WINDOW else MIC_WINDOW
    private val pending = if (language == VoiceLanguage.AUTO) FloatArray(window + BLOCK) else FloatArray(0)
    private var buffered = 0
    private var nextDetection = FIRST_CHECK
    private var detector = 0L
    private val confidence = FloatArray(1)
    private var candidate = ""
    private var elapsed = 0
    private var lang = if (language == VoiceLanguage.AUTO) "" else language.code
    private var handle = 0L
    private var text = ""
    private var tentative = false

    fun accept(block: FloatArray?): Dictation {
        elapsed += block?.size ?: 0
        val shortMic = block == null && mic != null && lang.isEmpty()
        if (lang.isEmpty()) {
            bufferUntilDetected(block)
        } else if (block != null) {
            push(block, block.size)
        }
        if (block == null && handle != 0L) {
            push(null, 0)
            if (shortMic && text.isBlank()) retryShortClip()
        }
        // A tentative language is useful in the live preview, but must not become a preference.
        val result = if (block == null && mic?.remember == false) "" else lang
        return Dictation(text, result, elapsed / SAMPLE_RATE)
    }

    private fun bufferUntilDetected(block: FloatArray?) {
        if (block != null) {
            block.copyInto(pending, buffered)
            buffered += block.size
        }
        val shouldDetect = buffered >= nextDetection || block == null
        if (buffered > 0 && shouldDetect) detect(block == null)
        if (lang.isNotEmpty()) push(pending, buffered)
    }

    private fun retryShortClip() {
        TinyNative.close(handle)
        handle = 0L
        lang = if (lang == "en") "es" else "en"
        push(pending, buffered)
        push(null, 0)
    }

    private fun detect(final: Boolean) {
        if (detector == 0L) {
            detector = TinyNative.openDetector(
                File(files, VoiceFiles.LID).readBytes(), File(files, VoiceFiles.VAD).readBytes(),
            )
            check(detector != 0L)
        }
        val guess = checkNotNull(TinyNative.detect(detector, pending, buffered, confidence))
        // Finish can repeat the last check on identical samples. It is not a second vote.
        val stable = if (mic == null) confidence[0] >= CONFIDENT || guess == candidate
        else !final && mic.confirmed(guess, confidence[0])
        // Match the browser worker: never let leading silence force a low-confidence first guess.
        if (guess.isEmpty() && !final) {
            pending.copyInto(pending, 0, buffered - SAMPLE_RATE, buffered)
            buffered = SAMPLE_RATE
        } else if (stable || final || buffered >= window) {
            lang = guess
            tentative = mic != null && !stable
            closeDetector()
        }
        candidate = guess
        nextDetection = minOf(buffered + DETECTION_STEP, window)
    }

    private fun push(block: FloatArray?, size: Int) {
        if (handle == 0L) {
            // The Spanish pack also supports English for undecided clips, as in the web worker.
            val name = if (lang == "en" && !tentative) VoiceFiles.EN else VoiceFiles.ES
            handle = TinyNative.open(File(files, name).path, File(files, VoiceFiles.VAD).path, lang == "en")
            check(handle != 0L)
        }
        val events = checkNotNull(TinyNative.push(handle, block, size))
        text = transcript.accept(events.decodeToString())
    }

    private fun closeDetector() {
        if (detector != 0L) TinyNative.closeDetector(detector)
        detector = 0L
    }

    fun close() {
        closeDetector()
        TinyNative.close(handle)
    }
}
