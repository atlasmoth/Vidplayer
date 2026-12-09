package ebuka.vidplayer.core.player

import androidx.annotation.OptIn
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import java.nio.ByteBuffer
import kotlin.math.abs

@OptIn(UnstableApi::class)
class DelayAudioProcessor : BaseAudioProcessor() {

    @Volatile
    private var targetDelayMs: Long = 0L

    private var appliedDelayMs: Long = 0L
    private var pendingSilenceBytes: Long = 0L
    private var pendingDropBytes: Long = 0L
    private val zeroChunk = ByteArray(4096)

    fun setDelayMs(delayMs: Long) {
        targetDelayMs = delayMs.coerceIn(-2_000L, 2_000L)
    }

    fun getDelayMs(): Long = targetDelayMs

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (!Util.isEncodingLinearPcm(inputAudioFormat.encoding) || inputAudioFormat.bytesPerFrame <= 0) {
            return AudioFormat.NOT_SET
        }
        return inputAudioFormat
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onFlush() {
        appliedDelayMs = targetDelayMs
        pendingSilenceBytes = if (appliedDelayMs > 0L) msToBytes(appliedDelayMs) else 0L
        pendingDropBytes = if (appliedDelayMs < 0L) msToBytes(-appliedDelayMs) else 0L
    }

    override fun onReset() {
        pendingSilenceBytes = 0L
        pendingDropBytes = 0L
        appliedDelayMs = 0L
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val currentTarget = targetDelayMs
        if (currentTarget != appliedDelayMs) {
            val deltaMs = currentTarget - appliedDelayMs
            appliedDelayMs = currentTarget
            if (deltaMs > 0L) {
                val addSilence = msToBytes(deltaMs)
                if (pendingDropBytes >= addSilence) {
                    pendingDropBytes -= addSilence
                } else {
                    pendingSilenceBytes += (addSilence - pendingDropBytes)
                    pendingDropBytes = 0L
                }
            } else if (deltaMs < 0L) {
                val addDrop = msToBytes(abs(deltaMs))
                if (pendingSilenceBytes >= addDrop) {
                    pendingSilenceBytes -= addDrop
                } else {
                    pendingDropBytes += (addDrop - pendingSilenceBytes)
                    pendingSilenceBytes = 0L
                }
            }
        }

        val frameSize = inputAudioFormat.bytesPerFrame.coerceAtLeast(1)

        if (pendingDropBytes > 0L && inputBuffer.hasRemaining()) {
            val rawDrop = minOf(pendingDropBytes, inputBuffer.remaining().toLong()).toInt()
            val alignedDrop = (rawDrop / frameSize) * frameSize
            if (alignedDrop > 0) {
                inputBuffer.position(inputBuffer.position() + alignedDrop)
                pendingDropBytes -= alignedDrop
            }
        }

        val remaining = inputBuffer.remaining()
        val maxSilencePerCall = msToBytes(250L).coerceAtLeast(frameSize.toLong())
        val silenceBytes = minOf(pendingSilenceBytes, maxSilencePerCall).toInt()
        val alignedSilence = (silenceBytes / frameSize) * frameSize

        if (alignedSilence == 0 && remaining == 0) return

        val output = replaceOutputBuffer(alignedSilence + remaining)
        var leftToZero = alignedSilence
        while (leftToZero > 0) {
            val chunk = minOf(leftToZero, zeroChunk.size)
            output.put(zeroChunk, 0, chunk)
            leftToZero -= chunk
        }
        pendingSilenceBytes -= alignedSilence

        if (remaining > 0) {
            output.put(inputBuffer)
        }
        output.flip()
    }

    private fun msToBytes(ms: Long): Long {
        if (ms <= 0L || inputAudioFormat == AudioFormat.NOT_SET) return 0L
        val frames = (inputAudioFormat.sampleRate.toLong() * ms) / 1_000L
        return frames * inputAudioFormat.bytesPerFrame.toLong()
    }
}
