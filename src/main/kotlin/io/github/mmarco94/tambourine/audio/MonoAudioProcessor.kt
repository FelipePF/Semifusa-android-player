package io.github.mmarco94.tambourine.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer

class MonoAudioProcessor : BaseAudioProcessor() {

    @Volatile
    var isMonoEnabled: Boolean = false

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        // Active for 2-channel (stereo) streams in standard PCM encodings
        return if (inputAudioFormat.channelCount == 2 &&
            (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT || inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT)
        ) {
            inputAudioFormat
        } else {
            AudioFormat.NOT_SET
        }
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        if (!isMonoEnabled) {
            // Stereo mode: pure bit-perfect pass-through
            val out = replaceOutputBuffer(remaining)
            out.put(inputBuffer)
            out.flip()
            return
        }

        // Mono mode: downmix L and R into (L + R) / 2 and duplicate to both output channels
        when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT -> {
                val frames = remaining / 4
                val out = replaceOutputBuffer(frames * 4)
                for (i in 0 until frames) {
                    val l = inputBuffer.short.toInt()
                    val r = inputBuffer.short.toInt()
                    val mono = ((l + r) shr 1).toShort()
                    out.putShort(mono)
                    out.putShort(mono)
                }
                if (inputBuffer.hasRemaining()) {
                    out.put(inputBuffer)
                }
                out.flip()
            }
            C.ENCODING_PCM_FLOAT -> {
                val frames = remaining / 8
                val out = replaceOutputBuffer(frames * 8)
                for (i in 0 until frames) {
                    val l = inputBuffer.float
                    val r = inputBuffer.float
                    val mono = (l + r) * 0.5f
                    out.putFloat(mono)
                    out.putFloat(mono)
                }
                if (inputBuffer.hasRemaining()) {
                    out.put(inputBuffer)
                }
                out.flip()
            }
            else -> {
                val out = replaceOutputBuffer(remaining)
                out.put(inputBuffer)
                out.flip()
            }
        }
    }
}
