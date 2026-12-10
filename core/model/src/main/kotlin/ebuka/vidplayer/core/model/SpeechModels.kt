package ebuka.vidplayer.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class SpeechPackId(
    val displayName: String,
    val subtitle: String,
    val expectedSizeBytes: Long,
    val downloadUrl: String,
    val folderName: String,
) {
    STT_MOONSHINE(
        displayName = "Moonshine Tiny EN (Subtitles)",
        subtitle = "28 MB · Offline speech-to-text & quote search",
        expectedSizeBytes = 29_500_000L,
        downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-moonshine-tiny-en-quantized-2026-02-27.tar.bz2",
        folderName = "sherpa-onnx-moonshine-tiny-en-quantized-2026-02-27",
    ),
    TTS_POCKET(
        displayName = "Gradium / Kyutai Pocket TTS",
        subtitle = "93 MB · Flow-matching voices + 10s voice cloning",
        expectedSizeBytes = 97_500_000L,
        downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/sherpa-onnx-pocket-tts-int8-2026-01-26.tar.bz2",
        folderName = "sherpa-onnx-pocket-tts-int8-2026-01-26",
    ),
    TTS_KOKORO(
        displayName = "Kokoro Studio Voices (11 Voices)",
        subtitle = "98 MB · 11 natural US & UK studio narrators",
        expectedSizeBytes = 103_000_000L,
        downloadUrl = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/kokoro-int8-en-v0_19.tar.bz2",
        folderName = "kokoro-int8-en-v0_19",
    ),
}

enum class SpeechPackStatus {
    NOT_DOWNLOADED,
    DOWNLOADING,
    EXTRACTING,
    READY,
    ERROR,
}

data class SpeechPackState(
    val packId: SpeechPackId,
    val status: SpeechPackStatus = SpeechPackStatus.NOT_DOWNLOADED,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = packId.expectedSizeBytes,
    val diskBytes: Long = 0L,
    val errorMessage: String? = null,
) {
    val progress: Float
        get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

data class VoicePackOption(
    val id: String,
    val displayName: String,
    val subtitle: String,
    val enginePackId: SpeechPackId,
    val speakerId: Int = 0,
    val referenceWavPath: String? = null,
    val isCustomClone: Boolean = false,
)

data class SubtitleGenerationState(
    val isGenerating: Boolean = false,
    val progressFraction: Float = 0f,
    val statusLabel: String? = null,
    val lastGeneratedPath: String? = null,
    val errorMessage: String? = null,
)
