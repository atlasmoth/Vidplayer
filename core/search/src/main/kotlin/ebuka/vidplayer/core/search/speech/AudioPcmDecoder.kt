package ebuka.vidplayer.core.search.speech

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

object AudioPcmDecoder {

    suspend fun decodeAudioChunks16k(
        context: Context,
        uriString: String,
        windowSeconds: Int = 16,
        onChunk: suspend (startMs: Long, endMs: Long, samples: FloatArray, progressFraction: Float) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            val uri = Uri.parse(uriString)
            if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
                extractor.setDataSource(uri.path!!)
            } else {
                extractor.setDataSource(context, uri, null)
            }

            var audioTrackIndex = -1
            var audioFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    audioFormat = fmt
                    break
                }
            }
            val fmt = audioFormat ?: error("No audio track found in video")
            extractor.selectTrack(audioTrackIndex)

            val mime = fmt.getString(MediaFormat.KEY_MIME) ?: error("Unknown audio MIME type")
            val durationUs = if (fmt.containsKey(MediaFormat.KEY_DURATION)) {
                fmt.getLong(MediaFormat.KEY_DURATION)
            } else 0L
            var sampleRate = if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            } else 44_100
            var channelCount = if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            } else 2

            codec = MediaCodec.createDecoderByType(mime).apply {
                configure(fmt, null, null, 0)
                start()
            }

            val targetRate = 16_000
            val targetChunkSamples = windowSeconds * targetRate
            val chunkBuffer = FloatArray(targetChunkSamples + targetRate * 4)
            var chunkLen = 0
            var chunkStartMs = 0L
            var totalOutSamples = 0L

            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false

            while (!outputDone) {
                currentCoroutineContext().ensureActive()

                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            val readSize = extractor.readSampleData(inBuf, 0)
                            if (readSize < 0) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(inIdx, 0, readSize, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(info, 10_000L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFmt = codec.outputFormat
                        if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channelCount = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        }
                    }
                    outIdx >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && info.size > 0) {
                            outBuf.position(info.offset)
                            outBuf.limit(info.offset + info.size)
                            val mono = pcm16BufferToMonoFloat(outBuf, channelCount.coerceAtLeast(1))
                            val resampled = resampleLinear(mono, sampleRate.coerceAtLeast(8_000), targetRate)

                            var srcPos = 0
                            while (srcPos < resampled.size) {
                                val space = chunkBuffer.size - chunkLen
                                val take = minOf(space, resampled.size - srcPos)
                                System.arraycopy(resampled, srcPos, chunkBuffer, chunkLen, take)
                                chunkLen += take
                                srcPos += take
                                totalOutSamples += take

                                if (chunkLen >= targetChunkSamples) {
                                    val splitAt = findQuietSplitPoint(chunkBuffer, chunkLen, targetChunkSamples)
                                    val slice = chunkBuffer.copyOf(splitAt)
                                    val endMs = chunkStartMs + (splitAt * 1_000L) / targetRate
                                    val progress = if (durationUs > 0L) {
                                        ((endMs * 1_000f) / durationUs.toFloat()).coerceIn(0f, 0.99f)
                                    } else 0.5f
                                    onChunk(chunkStartMs, endMs, slice, progress)

                                    val remainder = chunkLen - splitAt
                                    if (remainder > 0) {
                                        System.arraycopy(chunkBuffer, splitAt, chunkBuffer, 0, remainder)
                                    }
                                    chunkLen = remainder
                                    chunkStartMs = endMs
                                }
                            }
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }

            if (chunkLen >= targetRate / 3) {
                val slice = chunkBuffer.copyOf(chunkLen)
                val endMs = chunkStartMs + (chunkLen * 1_000L) / targetRate
                onChunk(chunkStartMs, endMs, slice, 1f)
            }
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    suspend fun decodeClipToPcm(
        context: Context,
        uri: Uri,
        targetSampleRate: Int = 24_000,
        maxSeconds: Int = 12,
    ): FloatArray = withContext(Dispatchers.IO) {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        val maxSamples = targetSampleRate * maxSeconds
        val outSamples = FloatArray(maxSamples)
        var written = 0
        try {
            if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
                extractor.setDataSource(uri.path!!)
            } else {
                extractor.setDataSource(context, uri, null)
            }
            var audioTrackIndex = -1
            var audioFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    audioFormat = fmt
                    break
                }
            }
            val fmt = audioFormat ?: error("Selected file has no audio track")
            extractor.selectTrack(audioTrackIndex)
            val mime = fmt.getString(MediaFormat.KEY_MIME) ?: error("Unknown audio MIME type")
            var sampleRate = if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 44_100
            var channelCount = if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 1

            codec = MediaCodec.createDecoderByType(mime).apply {
                configure(fmt, null, null, 0)
                start()
            }

            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            while (!outputDone && written < maxSamples) {
                currentCoroutineContext().ensureActive()
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            val read = extractor.readSampleData(inBuf, 0)
                            if (read < 0) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(inIdx, 0, read, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                }
                val outIdx = codec.dequeueOutputBuffer(info, 10_000L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFmt = codec.outputFormat
                        if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) sampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) channelCount = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    }
                    outIdx >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && info.size > 0) {
                            outBuf.position(info.offset)
                            outBuf.limit(info.offset + info.size)
                            val mono = pcm16BufferToMonoFloat(outBuf, channelCount.coerceAtLeast(1))
                            val resampled = resampleLinear(mono, sampleRate.coerceAtLeast(8_000), targetSampleRate)
                            val take = minOf(resampled.size, maxSamples - written)
                            System.arraycopy(resampled, 0, outSamples, written, take)
                            written += take
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true
                    }
                }
            }
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
        outSamples.copyOf(written)
    }

    fun writePcm16Wav(file: File, samples: FloatArray, sampleRate: Int) {
        file.parentFile?.mkdirs()
        val dataSize = samples.size * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(36 + dataSize)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16)
            putShort(1)
            putShort(1)
            putInt(sampleRate)
            putInt(sampleRate * 2)
            putShort(2)
            putShort(16)
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(dataSize)
        }
        val pcmBytes = ByteBuffer.allocate(dataSize).order(ByteOrder.LITTLE_ENDIAN)
        for (s in samples) {
            val v = (s.coerceIn(-1f, 1f) * 32767f).toInt().toShort()
            pcmBytes.putShort(v)
        }
        file.outputStream().use { out ->
            out.write(header.array())
            out.write(pcmBytes.array())
        }
    }

    fun readWavMonoFloat(file: File): Pair<FloatArray, Int>? {
        if (!file.exists() || file.length() < 44L) return null
        return runCatching {
            RandomAccessFile(file, "r").use { raf ->
                val bytes = ByteArray(raf.length().toInt())
                raf.readFully(bytes)
                val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
                if (bytes.size < 44) return null
                var pos = 12
                var sampleRate = 24_000
                var channels = 1
                var bitsPerSample = 16
                var dataStart = -1
                var dataLen = 0
                while (pos + 8 <= bytes.size) {
                    val id = String(bytes, pos, 4, Charsets.US_ASCII)
                    val chunkSize = buf.getInt(pos + 4)
                    val payloadStart = pos + 8
                    if (id == "fmt " && payloadStart + 16 <= bytes.size) {
                        channels = buf.getShort(payloadStart + 2).toInt().coerceAtLeast(1)
                        sampleRate = buf.getInt(payloadStart + 4).coerceAtLeast(8_000)
                        bitsPerSample = buf.getShort(payloadStart + 14).toInt().coerceAtLeast(16)
                    } else if (id == "data") {
                        dataStart = payloadStart
                        dataLen = chunkSize.coerceAtMost(bytes.size - payloadStart)
                        break
                    }
                    pos = payloadStart + chunkSize + (chunkSize and 1)
                }
                if (dataStart < 0 || dataLen <= 0) return null
                val bytesPerSample = (bitsPerSample / 8).coerceAtLeast(2)
                val frameCount = dataLen / (bytesPerSample * channels)
                val out = FloatArray(frameCount)
                var offset = dataStart
                for (i in 0 until frameCount) {
                    var sum = 0f
                    for (c in 0 until channels) {
                        val s = if (bitsPerSample == 16) {
                            buf.getShort(offset).toFloat() / 32768f
                        } else if (bitsPerSample == 32) {
                            buf.getFloat(offset)
                        } else {
                            0f
                        }
                        sum += s
                        offset += bytesPerSample
                    }
                    out[i] = (sum / channels).coerceIn(-1f, 1f)
                }
                out to sampleRate
            }
        }.getOrNull()
    }

    private fun pcm16BufferToMonoFloat(buffer: ByteBuffer, channels: Int): FloatArray {
        val dup = buffer.slice().order(ByteOrder.LITTLE_ENDIAN)
        val totalShorts = dup.remaining() / 2
        val frames = totalShorts / channels
        val out = FloatArray(frames)
        for (i in 0 until frames) {
            var acc = 0f
            for (c in 0 until channels) {
                acc += dup.short.toFloat() / 32768f
            }
            out[i] = acc / channels
        }
        return out
    }

    private fun resampleLinear(input: FloatArray, srcRate: Int, dstRate: Int): FloatArray {
        if (input.isEmpty() || srcRate == dstRate) return input
        val ratio = srcRate.toDouble() / dstRate.toDouble()
        val outLen = (input.size / ratio).toInt().coerceAtLeast(1)
        val out = FloatArray(outLen)
        for (i in 0 until outLen) {
            val srcPos = i * ratio
            val idx = srcPos.toInt()
            val frac = (srcPos - idx).toFloat()
            val a = input[idx.coerceAtMost(input.lastIndex)]
            val b = input[(idx + 1).coerceAtMost(input.lastIndex)]
            out[i] = a + (b - a) * frac
        }
        return out
    }

    private fun findQuietSplitPoint(buf: FloatArray, len: Int, target: Int): Int {
        val searchStart = (target - 32_000).coerceAtLeast(target / 2)
        val searchEnd = minOf(len, target)
        val window = 1_600
        if (searchEnd - searchStart < window * 2) return searchEnd
        var bestPos = searchEnd
        var bestEnergy = Float.MAX_VALUE
        var pos = searchStart
        while (pos + window <= searchEnd) {
            var energy = 0f
            for (i in pos until pos + window step 8) {
                energy += abs(buf[i])
            }
            if (energy < bestEnergy) {
                bestEnergy = energy
                bestPos = pos + window / 2
            }
            pos += window / 2
        }
        return bestPos
    }
}
