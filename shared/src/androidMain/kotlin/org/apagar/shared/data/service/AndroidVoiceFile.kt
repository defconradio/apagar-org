package org.apagar.shared.data.service

import android.content.res.AssetFileDescriptor
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.apagar.shared.domain.service.VoiceFile

internal class AndroidVoiceFile(val uri: Uri) : VoiceFile

private const val POLL_US = 10_000L
private const val PCM_16_SCALE = 32768f
private const val PCM_8_CENTER = 128

/** Decode only the first audio track. No URL input, temporary copy or video decoder. */
internal suspend fun decodeAudioTrack(source: AssetFileDescriptor, emit: (FloatArray) -> Unit) {
    val extractor = MediaExtractor()
    try {
        extractor.setDataSource(source)
        val index = (0 until extractor.trackCount).first {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        }
        extractor.selectTrack(index)
        val format = extractor.getTrackFormat(index)
        val codec = MediaCodec.createDecoderByType(checkNotNull(format.getString(MediaFormat.KEY_MIME)))
        try {
            codec.configure(format, null, null, 0)
            codec.start()
            codec.decode(extractor, emit)
        } finally {
            codec.release()
        }
    } finally {
        extractor.release()
    }
}

private suspend fun MediaCodec.decode(extractor: MediaExtractor, emit: (FloatArray) -> Unit) {
    val info = MediaCodec.BufferInfo()
    val pcm = SpeechPcm(emit)
    var inputDone = false
    while (true) {
        currentCoroutineContext().ensureActive()
        if (!inputDone) inputDone = queueNextSample(extractor)
        val index = dequeueOutputBuffer(info, if (inputDone) POLL_US else 0L)
        if (index >= 0) {
            drainOutput(index, info, pcm)
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
        }
    }
    pcm.finish()
}

/** Returns true only after queuing end-of-stream, not when waiting for a free buffer. */
private fun MediaCodec.queueNextSample(extractor: MediaExtractor): Boolean {
    val index = dequeueInputBuffer(POLL_US)
    if (index < 0) return false
    val size = extractor.readSampleData(checkNotNull(getInputBuffer(index)), 0)
    if (size < 0) {
        queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
    } else {
        queueInputBuffer(index, 0, size, extractor.sampleTime, 0)
        extractor.advance()
    }
    return size < 0
}

private fun MediaCodec.drainOutput(index: Int, info: MediaCodec.BufferInfo, pcm: SpeechPcm) {
    try {
        if (info.size > 0) {
            pcm.accept(checkNotNull(getOutputBuffer(index)).order(ByteOrder.nativeOrder()), getOutputFormat(index))
        }
    } finally {
        releaseOutputBuffer(index, false)
    }
}

/** Preserve fractional sample position across codec buffers, including 44.1 kHz input. */
private class SpeechPcm(private val emit: (FloatArray) -> Unit) {
    private val block = FloatArray(BLOCK)
    private var count = 0
    private var sampleRate = 0
    private var phase = 0
    private var sum = 0f

    fun accept(pcm: ByteBuffer, format: MediaFormat) {
        val rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        require(rate > 0 && channels > 0)
        if (rate != sampleRate) {
            sampleRate = rate
            phase = 0
            sum = 0f
        }
        val encoding = if (format.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
            format.getInteger(MediaFormat.KEY_PCM_ENCODING)
        } else AudioFormat.ENCODING_PCM_16BIT
        while (pcm.hasRemaining()) {
            var mono = 0f
            repeat(channels) {
                mono += when (encoding) {
                    AudioFormat.ENCODING_PCM_FLOAT -> pcm.float
                    AudioFormat.ENCODING_PCM_16BIT -> pcm.short / PCM_16_SCALE
                    AudioFormat.ENCODING_PCM_8BIT ->
                        (pcm.get().toUByte().toInt() - PCM_8_CENTER) / PCM_8_CENTER.toFloat()
                    else -> error("Unsupported PCM encoding")
                }
            }
            add(mono / channels, rate)
        }
    }

    private fun add(sample: Float, rate: Int) {
        var remaining = SAMPLE_RATE
        while (remaining > 0) {
            val part = minOf(remaining, rate - phase)
            sum += sample * part
            phase += part
            remaining -= part
            if (phase == rate) {
                block[count++] = sum / rate
                sum = 0f
                phase = 0
                if (count == block.size) {
                    emit(block)
                    count = 0
                }
            }
        }
    }

    fun finish() {
        if (count > 0) emit(block.copyOf(count))
    }
}
