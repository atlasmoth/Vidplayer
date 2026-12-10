package ebuka.vidplayer.core.search.speech

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.k2fsa.sherpa.onnx.GenerationConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsKokoroModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsPocketModelConfig
import ebuka.vidplayer.core.model.SpeechPackId
import ebuka.vidplayer.core.model.VoicePackOption
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

class AiDubController(
    private val speechModelManager: SpeechModelManager,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val ttsMutex = Mutex()
    private var loadedPackId: SpeechPackId? = null
    private var tts: OfflineTts? = null
    private var cachedRefPath: String? = null
    private var cachedRefAudio: Pair<FloatArray, Int>? = null

    @Volatile
    private var activeTrack: AudioTrack? = null
    private var speakJob: Job? = null
    private var lastSpokenNormalized: String = ""

    fun speakSubtitle(
        rawCueText: String,
        voice: VoicePackOption,
        speed: Float = 1.05f,
        onDuckChanged: (ducked: Boolean) -> Unit,
    ) {
        val cleaned = cleanSubtitleText(rawCueText)
        if (cleaned.length < 2) return
        if (cleaned == lastSpokenNormalized) return
        lastSpokenNormalized = cleaned

        stopCurrentAudioOnly()
        speakJob = scope.launch {
            try {
                val synthesized = ttsMutex.withLock {
                    val engine = ensureTtsLocked(voice.enginePackId) ?: return@withLock null
                    when (voice.enginePackId) {
                        SpeechPackId.TTS_POCKET -> {
                            val ref = loadReferenceWavLocked(voice.referenceWavPath) ?: return@withLock null
                            val genConfig = GenerationConfig(
                                speed = speed.coerceIn(0.75f, 1.5f),
                                referenceAudio = ref.first,
                                referenceSampleRate = ref.second,
                                numSteps = 5,
                            )
                            engine.generateWithConfig(cleaned, genConfig)
                        }
                        SpeechPackId.TTS_KOKORO -> {
                            engine.generate(
                                text = cleaned,
                                sid = voice.speakerId,
                                speed = speed.coerceIn(0.75f, 1.5f),
                            )
                        }
                        else -> null
                    }
                } ?: return@launch

                ensureActive()
                if (synthesized.samples.isEmpty()) return@launch
                onDuckChanged(true)
                try {
                    playPcmFloatBlocking(synthesized.samples, synthesized.sampleRate)
                } finally {
                    onDuckChanged(false)
                }
            } catch (_: CancellationException) {
                onDuckChanged(false)
            } catch (_: Exception) {
                onDuckChanged(false)
            }
        }
    }

    fun stop(onDuckChanged: ((Boolean) -> Unit)? = null) {
        lastSpokenNormalized = ""
        stopCurrentAudioOnly()
        onDuckChanged?.invoke(false)
    }

    fun release() {
        stop()
        scope.launch {
            ttsMutex.withLock {
                runCatching { tts?.release() }
                tts = null
                loadedPackId = null
                cachedRefPath = null
                cachedRefAudio = null
            }
        }
    }

    private fun stopCurrentAudioOnly() {
        speakJob?.cancel()
        speakJob = null
        val track = activeTrack
        activeTrack = null
        if (track != null) {
            runCatching { track.pause() }
            runCatching { track.flush() }
            runCatching { track.stop() }
            runCatching { track.release() }
        }
    }

    private fun ensureTtsLocked(packId: SpeechPackId): OfflineTts? {
        if (!speechModelManager.isPackReady(packId)) return null
        if (loadedPackId == packId && tts != null) return tts

        runCatching { tts?.release() }
        tts = null
        loadedPackId = null

        val dir = speechModelManager.packDir(packId)
        val modelConfig = when (packId) {
            SpeechPackId.TTS_POCKET -> OfflineTtsModelConfig(
                pocket = OfflineTtsPocketModelConfig(
                    lmFlow = File(dir, "lm_flow.int8.onnx").absolutePath,
                    lmMain = File(dir, "lm_main.int8.onnx").absolutePath,
                    encoder = File(dir, "encoder.onnx").absolutePath,
                    decoder = File(dir, "decoder.int8.onnx").absolutePath,
                    textConditioner = File(dir, "text_conditioner.onnx").absolutePath,
                    vocabJson = File(dir, "vocab.json").absolutePath,
                    tokenScoresJson = File(dir, "token_scores.json").absolutePath,
                    voiceEmbeddingCacheCapacity = 32,
                ),
                numThreads = 4,
                debug = false,
                provider = "cpu",
            )
            SpeechPackId.TTS_KOKORO -> OfflineTtsModelConfig(
                kokoro = OfflineTtsKokoroModelConfig(
                    model = File(dir, "model.int8.onnx").absolutePath,
                    voices = File(dir, "voices.bin").absolutePath,
                    tokens = File(dir, "tokens.txt").absolutePath,
                    dataDir = File(dir, "espeak-ng-data").absolutePath,
                ),
                numThreads = 4,
                debug = false,
                provider = "cpu",
            )
            else -> return null
        }

        val config = OfflineTtsConfig(model = modelConfig)
        return runCatching {
            OfflineTts(assetManager = null, config = config).also {
                tts = it
                loadedPackId = packId
            }
        }.getOrNull()
    }

    private fun loadReferenceWavLocked(path: String?): Pair<FloatArray, Int>? {
        if (path.isNullOrBlank()) return null
        if (cachedRefPath == path && cachedRefAudio != null) return cachedRefAudio
        val loaded = AudioPcmDecoder.readWavMonoFloat(File(path)) ?: return null
        cachedRefPath = path
        cachedRefAudio = loaded
        return loaded
    }

    private fun playPcmFloatBlocking(samples: FloatArray, sampleRate: Int) {
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_FLOAT,
        ).coerceAtLeast(samples.size * 4)

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setBufferSizeInBytes(minBuf)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        activeTrack = track
        try {
            track.play()
            var offset = 0
            while (offset < samples.size && activeTrack === track) {
                val chunk = minOf(4_096, samples.size - offset)
                val written = track.write(samples, offset, chunk, AudioTrack.WRITE_BLOCKING)
                if (written <= 0) break
                offset += written
            }
            if (activeTrack === track) {
                track.stop()
            }
        } finally {
            if (activeTrack === track) {
                activeTrack = null
            }
            runCatching { track.release() }
        }
    }

    private fun cleanSubtitleText(raw: String): String {
        return raw
            .replace(Regex("\\{\\\\[^}]*\\}"), "")
            .replace(Regex("<[^>]*>"), "")
            .replace('\n', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
