package ebuka.vidplayer.core.search.speech

import android.content.Context
import android.net.Uri
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineMoonshineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import ebuka.vidplayer.core.data.local.vector.VideoVectorEntity
import ebuka.vidplayer.core.model.SpeechPackId
import ebuka.vidplayer.core.model.VideoItem
import ebuka.vidplayer.core.search.LiteRtEmbeddingClient
import ebuka.vidplayer.core.search.VectorIndexStore
import ebuka.vidplayer.core.search.VisualModelManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

class OfflineSubtitleGenerator(
    private val context: Context,
    private val speechModelManager: SpeechModelManager,
    private val visualModelManager: VisualModelManager,
    private val embeddingClient: LiteRtEmbeddingClient,
    private val vectorIndexStore: VectorIndexStore,
) {
    private val mutex = Mutex()
    private var recognizer: OfflineRecognizer? = null

    private val subtitleCacheDir: File
        get() = File(context.filesDir, "ai_subtitles").apply { mkdirs() }

    fun cachedSubtitleFile(videoId: String): File = File(subtitleCacheDir, "$videoId.srt")

    suspend fun generateSubtitles(
        video: VideoItem,
        onProgress: (fraction: Float, label: String) -> Unit,
    ): Result<Uri> = withContext(Dispatchers.IO) {
        if (!speechModelManager.isPackReady(SpeechPackId.STT_MOONSHINE)) {
            return@withContext Result.failure(
                IllegalStateException("Download the 28 MB Moonshine subtitle model first"),
            )
        }

        mutex.withLock {
            runCatching {
                onProgress(0.02f, "Loading Moonshine STT…")
                val rec = ensureRecognizerLocked()
                val cues = ArrayList<Triple<Long, Long, String>>()

                AudioPcmDecoder.decodeAudioChunks16k(
                    context = context,
                    uriString = video.uri,
                    windowSeconds = 16,
                ) { startMs, endMs, samples, fraction ->
                    onProgress((0.05f + fraction * 0.85f).coerceIn(0.05f, 0.90f), "Transcribing ${formatClock(startMs)}…")
                    val stream = rec.createStream()
                    try {
                        stream.acceptWaveform(samples, 16_000)
                        rec.decode(stream)
                        val text = rec.getResult(stream).text.trim()
                        if (text.isNotBlank()) {
                            cues += Triple(startMs, endMs, text)
                        }
                    } finally {
                        stream.release()
                    }
                }

                if (cues.isEmpty()) {
                    error("No clear speech detected in this video")
                }

                val outFile = cachedSubtitleFile(video.id)
                outFile.writeText(buildSrt(cues), Charsets.UTF_8)

                // Index spoken transcript segments into ObjectBox HNSW for spoken-word search.
                if (visualModelManager.isModelReady()) {
                    onProgress(0.93f, "Indexing spoken quotes for search…")
                    indexTranscriptIntoObjectBox(video, cues)
                }

                onProgress(1f, "Generated ${cues.size} subtitle segments")
                Uri.fromFile(outFile)
            }
        }
    }

    fun release() {
        runCatching { recognizer?.release() }
        recognizer = null
    }

    private fun ensureRecognizerLocked(): OfflineRecognizer {
        recognizer?.let { return it }
        val dir = speechModelManager.packDir(SpeechPackId.STT_MOONSHINE)
        val moonshine = OfflineMoonshineModelConfig(
            preprocessor = "",
            encoder = File(dir, "encoder_model.ort").absolutePath,
            uncachedDecoder = "",
            cachedDecoder = "",
            mergedDecoder = File(dir, "decoder_model_merged.ort").absolutePath,
        )
        val modelConfig = OfflineModelConfig(
            moonshine = moonshine,
            tokens = File(dir, "tokens.txt").absolutePath,
            numThreads = 4,
            debug = false,
            provider = "cpu",
        )
        val config = OfflineRecognizerConfig(
            featConfig = FeatureConfig(sampleRate = 16_000, featureDim = 80),
            modelConfig = modelConfig,
            decodingMethod = "greedy_search",
        )
        return OfflineRecognizer(assetManager = null, config = config).also {
            recognizer = it
        }
    }

    private suspend fun indexTranscriptIntoObjectBox(
        video: VideoItem,
        cues: List<Triple<Long, Long, String>>,
    ) {
        val grouped = cues.chunked(3).map { group ->
            val startMs = group.first().first
            val combinedText = group.joinToString(" ") { it.third }.take(380)
            startMs to combinedText
        }
        val embeddings = embeddingClient.embedVideoMetadataBatch(
            grouped.map { (_, text) -> video.title to text },
        )
        val nowMs = System.currentTimeMillis()
        val entities = ArrayList<VideoVectorEntity>(grouped.size)
        for (i in grouped.indices) {
            val vec = embeddings.getOrNull(i) ?: continue
            entities += VideoVectorEntity(
                0L,
                video.id,
                video.sourceId,
                grouped[i].first,
                VideoVectorEntity.PASS_FAST,
                VisualModelManager.MODEL_VERSION,
                nowMs,
                vec,
            )
        }
        if (entities.isNotEmpty()) {
            vectorIndexStore.appendVideoVectors(entities)
        }
    }

    private fun buildSrt(cues: List<Triple<Long, Long, String>>): String {
        val sb = StringBuilder(cues.size * 80)
        cues.forEachIndexed { idx, (startMs, endMs, text) ->
            sb.append(idx + 1).append('\n')
            sb.append(formatSrtTime(startMs)).append(" --> ").append(formatSrtTime(endMs)).append('\n')
            sb.append(text).append("\n\n")
        }
        return sb.toString()
    }

    private fun formatSrtTime(ms: Long): String {
        val clamped = ms.coerceAtLeast(0L)
        val hours = clamped / 3_600_000L
        val minutes = (clamped % 3_600_000L) / 60_000L
        val seconds = (clamped % 60_000L) / 1_000L
        val millis = clamped % 1_000L
        return String.format(Locale.US, "%02d:%02d:%02d,%03d", hours, minutes, seconds, millis)
    }

    private fun formatClock(ms: Long): String {
        val totalSec = (ms / 1_000L).coerceAtLeast(0L)
        return String.format(Locale.US, "%d:%02d", totalSec / 60, totalSec % 60)
    }
}
