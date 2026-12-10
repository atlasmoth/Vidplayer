package ebuka.vidplayer.core.search.speech

import android.content.Context
import android.net.Uri
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.workDataOf
import ebuka.vidplayer.core.model.SpeechPackId
import ebuka.vidplayer.core.model.SpeechPackState
import ebuka.vidplayer.core.model.SpeechPackStatus
import ebuka.vidplayer.core.model.VoicePackOption
import ebuka.vidplayer.core.search.work.SpeechPackDownloadWorker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

class SpeechModelManager(
    private val context: Context,
    baseHttpClient: OkHttpClient,
) {
    private val downloadMutexes = SpeechPackId.entries.associateWith { Mutex() }
    private val downloadClient = baseHttpClient.newBuilder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val speechRootDir: File
        get() = File(context.filesDir, "speech_models").apply { mkdirs() }

    private val customVoicesDir: File
        get() = File(speechRootDir, "custom_voices").apply { mkdirs() }

    private val _packs = MutableStateFlow(readAllPackStates())
    val packs: StateFlow<Map<SpeechPackId, SpeechPackState>> = _packs.asStateFlow()

    private val _availableVoices = MutableStateFlow(scanAvailableVoices())
    val availableVoices: StateFlow<List<VoicePackOption>> = _availableVoices.asStateFlow()

    fun packDir(packId: SpeechPackId): File = File(speechRootDir, packId.folderName)

    fun isPackReady(packId: SpeechPackId): Boolean {
        val dir = packDir(packId)
        if (!dir.exists() || !dir.isDirectory) return false
        return when (packId) {
            SpeechPackId.STT_MOONSHINE ->
                File(dir, "encoder_model.ort").exists() &&
                    File(dir, "decoder_model_merged.ort").exists() &&
                    File(dir, "tokens.txt").exists()
            SpeechPackId.TTS_POCKET ->
                File(dir, "lm_flow.int8.onnx").exists() &&
                    File(dir, "lm_main.int8.onnx").exists() &&
                    File(dir, "encoder.onnx").exists() &&
                    File(dir, "decoder.int8.onnx").exists() &&
                    File(dir, "text_conditioner.onnx").exists() &&
                    File(dir, "vocab.json").exists() &&
                    File(dir, "token_scores.json").exists()
            SpeechPackId.TTS_KOKORO ->
                File(dir, "model.int8.onnx").exists() &&
                    File(dir, "voices.bin").exists() &&
                    File(dir, "tokens.txt").exists() &&
                    File(dir, "espeak-ng-data").isDirectory
        }
    }

    fun schedulePackDownload(packId: SpeechPackId) {
        if (isPackReady(packId)) {
            refreshAll()
            return
        }
        updatePackState(packId) {
            it.copy(status = SpeechPackStatus.DOWNLOADING, errorMessage = null)
        }
        val request = OneTimeWorkRequestBuilder<SpeechPackDownloadWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build(),
            )
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15L, TimeUnit.SECONDS)
            .setInputData(workDataOf(SpeechPackDownloadWorker.KEY_PACK_ID to packId.name))
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            SpeechPackDownloadWorker.workNameFor(packId),
            ExistingWorkPolicy.KEEP,
            request,
        )
    }

    fun cancelPackDownload(packId: SpeechPackId) {
        WorkManager.getInstance(context).cancelUniqueWork(SpeechPackDownloadWorker.workNameFor(packId))
        refreshPack(packId)
    }

    fun deletePack(packId: SpeechPackId) {
        cancelPackDownload(packId)
        runCatching { packDir(packId).deleteRecursively() }
        runCatching { partArchiveFile(packId).delete() }
        refreshAll()
    }

    suspend fun importCustomVoiceClip(uri: Uri, rawName: String): Result<VoicePackOption> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cleanName = rawName.trim().ifBlank { "Custom voice" }
                val safeSlug = cleanName.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "voice" }
                val outFile = File(customVoicesDir, "${safeSlug}_${System.currentTimeMillis()}.wav")
                val samples = AudioPcmDecoder.decodeClipToPcm(
                    context = context,
                    uri = uri,
                    targetSampleRate = 24_000,
                    maxSeconds = 12,
                )
                require(samples.size >= 24_000) { "Voice sample must be at least 1 second of audio" }
                AudioPcmDecoder.writePcm16Wav(outFile, samples, 24_000)
                refreshAll()
                VoicePackOption(
                    id = "pocket_custom_${outFile.nameWithoutExtension}",
                    displayName = cleanName,
                    subtitle = "Cloned Pocket voice",
                    enginePackId = SpeechPackId.TTS_POCKET,
                    referenceWavPath = outFile.absolutePath,
                    isCustomClone = true,
                )
            }
        }

    fun deleteCustomVoice(voice: VoicePackOption) {
        if (!voice.isCustomClone || voice.referenceWavPath == null) return
        runCatching { File(voice.referenceWavPath).delete() }
        refreshAll()
    }

    suspend fun downloadAndExtractBlocking(
        packId: SpeechPackId,
        onProgress: suspend (downloaded: Long, total: Long, extracting: Boolean) -> Unit = { _, _, _ -> },
    ): Boolean = withContext(Dispatchers.IO) {
        val mutex = downloadMutexes.getValue(packId)
        mutex.withLock {
            if (isPackReady(packId)) {
                refreshAll()
                return@withLock true
            }

            val archiveFile = partArchiveFile(packId)
            val existingBytes = if (archiveFile.exists()) archiveFile.length() else 0L
            updatePackState(packId) {
                it.copy(
                    status = SpeechPackStatus.DOWNLOADING,
                    downloadedBytes = existingBytes,
                    totalBytes = packId.expectedSizeBytes,
                    errorMessage = null,
                )
            }
            onProgress(existingBytes, packId.expectedSizeBytes, false)

            try {
                val reqBuilder = Request.Builder().url(packId.downloadUrl)
                if (existingBytes > 0L) {
                    reqBuilder.addHeader("Range", "bytes=$existingBytes-")
                }

                downloadClient.newCall(reqBuilder.build()).execute().use { response ->
                    val isResume = response.code == 206 && existingBytes > 0L
                    if (!response.isSuccessful && response.code != 206) {
                        if (response.code == 416 && archiveFile.exists()) archiveFile.delete()
                        throw IllegalStateException("Download failed (HTTP ${response.code})")
                    }

                    val body = response.body
                    val contentLen = body.contentLength()
                    val totalBytes = when {
                        isResume && contentLen > 0L -> existingBytes + contentLen
                        contentLen > 0L -> contentLen
                        else -> packId.expectedSizeBytes
                    }
                    if (!isResume && archiveFile.exists()) archiveFile.delete()

                    var written = if (isResume) existingBytes else 0L
                    var lastEmitAt = 0L
                    body.byteStream().use { input ->
                        FileOutputStream(archiveFile, isResume).use { output ->
                            val buf = ByteArray(64 * 1024)
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val n = input.read(buf)
                                if (n == -1) break
                                output.write(buf, 0, n)
                                written += n
                                val now = System.currentTimeMillis()
                                if (now - lastEmitAt >= 250L || written >= totalBytes) {
                                    lastEmitAt = now
                                    val clamped = totalBytes.coerceAtLeast(written)
                                    updatePackState(packId) {
                                        it.copy(
                                            status = SpeechPackStatus.DOWNLOADING,
                                            downloadedBytes = written,
                                            totalBytes = clamped,
                                        )
                                    }
                                    onProgress(written, clamped, false)
                                }
                            }
                            output.flush()
                        }
                    }
                }

                updatePackState(packId) { it.copy(status = SpeechPackStatus.EXTRACTING) }
                onProgress(archiveFile.length(), archiveFile.length(), true)

                extractTarBz2(archiveFile, speechRootDir)
                runCatching { archiveFile.delete() }

                if (!isPackReady(packId)) {
                    throw IllegalStateException("Extracted model files are incomplete")
                }
                refreshAll()
                true
            } catch (ce: CancellationException) {
                refreshPack(packId)
                throw ce
            } catch (e: Exception) {
                updatePackState(packId) {
                    it.copy(
                        status = SpeechPackStatus.ERROR,
                        errorMessage = e.message ?: "Pack download failed",
                    )
                }
                throw e
            }
        }
    }

    fun refreshAll() {
        _packs.value = readAllPackStates()
        _availableVoices.value = scanAvailableVoices()
    }

    fun refreshPack(packId: SpeechPackId) {
        updatePackState(packId) { readSinglePackState(packId) }
        _availableVoices.value = scanAvailableVoices()
    }

    private fun partArchiveFile(packId: SpeechPackId): File =
        File(speechRootDir, "${packId.folderName}.tar.bz2.part")

    private fun readAllPackStates(): Map<SpeechPackId, SpeechPackState> =
        SpeechPackId.entries.associateWith { readSinglePackState(it) }

    private fun readSinglePackState(packId: SpeechPackId): SpeechPackState {
        return if (isPackReady(packId)) {
            val bytes = dirSizeBytes(packDir(packId))
            SpeechPackState(
                packId = packId,
                status = SpeechPackStatus.READY,
                downloadedBytes = bytes,
                totalBytes = bytes,
                diskBytes = bytes,
            )
        } else {
            val partial = partArchiveFile(packId).takeIf { it.exists() }?.length() ?: 0L
            SpeechPackState(
                packId = packId,
                status = SpeechPackStatus.NOT_DOWNLOADED,
                downloadedBytes = partial,
                totalBytes = packId.expectedSizeBytes,
            )
        }
    }

    private fun updatePackState(packId: SpeechPackId, transform: (SpeechPackState) -> SpeechPackState) {
        _packs.update { map ->
            val current = map[packId] ?: SpeechPackState(packId)
            map + (packId to transform(current))
        }
    }

    private fun scanAvailableVoices(): List<VoicePackOption> {
        val out = ArrayList<VoicePackOption>()

        if (isPackReady(SpeechPackId.TTS_POCKET)) {
            val testWavs = File(packDir(SpeechPackId.TTS_POCKET), "test_wavs")
                .listFiles { f -> f.isFile && f.extension.equals("wav", ignoreCase = true) }
                ?.sortedBy { it.name.lowercase() }
                .orEmpty()
            for (wav in testWavs) {
                val clean = wav.nameWithoutExtension.replace('_', ' ')
                    .replaceFirstChar { it.uppercaseChar() }
                out += VoicePackOption(
                    id = "pocket_${wav.nameWithoutExtension.lowercase()}",
                    displayName = "$clean (Pocket)",
                    subtitle = "Gradium / Kyutai Pocket TTS",
                    enginePackId = SpeechPackId.TTS_POCKET,
                    referenceWavPath = wav.absolutePath,
                )
            }
            val customWavs = customVoicesDir
                .listFiles { f -> f.isFile && f.extension.equals("wav", ignoreCase = true) }
                ?.sortedByDescending { it.lastModified() }
                .orEmpty()
            for (wav in customWavs) {
                val label = wav.nameWithoutExtension.substringBeforeLast('_')
                    .replace('_', ' ')
                    .replaceFirstChar { it.uppercaseChar() }
                out += VoicePackOption(
                    id = "pocket_custom_${wav.nameWithoutExtension}",
                    displayName = "$label (Clone)",
                    subtitle = "Custom cloned voice",
                    enginePackId = SpeechPackId.TTS_POCKET,
                    referenceWavPath = wav.absolutePath,
                    isCustomClone = true,
                )
            }
        }

        if (isPackReady(SpeechPackId.TTS_KOKORO)) {
            out.addAll(KOKORO_VOICES)
        }

        return out
    }

    private suspend fun extractTarBz2(archiveFile: File, destRoot: File) {
        val canonicalRoot = destRoot.canonicalPath
        FileInputStream(archiveFile).use { fis ->
            BufferedInputStream(fis, 64 * 1024).use { bis ->
                BZip2CompressorInputStream(bis).use { bzis ->
                    TarArchiveInputStream(bzis).use { tis ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val entry = tis.nextEntry ?: break
                            val outFile = File(destRoot, entry.name)
                            if (!outFile.canonicalPath.startsWith(canonicalRoot)) continue
                            if (entry.isDirectory) {
                                outFile.mkdirs()
                            } else {
                                outFile.parentFile?.mkdirs()
                                FileOutputStream(outFile).use { fos ->
                                    while (true) {
                                        val n = tis.read(buf)
                                        if (n == -1) break
                                        fos.write(buf, 0, n)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun dirSizeBytes(dir: File): Long {
        if (!dir.exists()) return 0L
        var sum = 0L
        dir.walkTopDown().forEach { f ->
            if (f.isFile) sum += f.length()
        }
        return sum
    }

    companion object {
        val KOKORO_VOICES: List<VoicePackOption> = listOf(
            VoicePackOption("kokoro_af", "Heart · US Female", "Kokoro Studio", SpeechPackId.TTS_KOKORO, speakerId = 0),
            VoicePackOption("kokoro_af_bella", "Bella · US Female", "Kokoro Studio", SpeechPackId.TTS_KOKORO, speakerId = 1),
            VoicePackOption("kokoro_af_nicole", "Nicole · US Female", "Kokoro Studio", SpeechPackId.TTS_KOKORO, speakerId = 2),
            VoicePackOption("kokoro_af_sarah", "Sarah · US Female", "Kokoro Studio", SpeechPackId.TTS_KOKORO, speakerId = 3),
            VoicePackOption("kokoro_af_sky", "Sky · US Female", "Kokoro Studio", SpeechPackId.TTS_KOKORO, speakerId = 4),
            VoicePackOption("kokoro_am_adam", "Adam · US Male", "Kokoro Studio", SpeechPackId.TTS_KOKORO, speakerId = 5),
            VoicePackOption("kokoro_am_michael", "Michael · US Male", "Kokoro Studio", SpeechPackId.TTS_KOKORO, speakerId = 6),
            VoicePackOption("kokoro_bf_emma", "Emma · UK Female", "Kokoro Studio", SpeechPackId.TTS_KOKORO, speakerId = 7),
            VoicePackOption("kokoro_bf_isabella", "Isabella · UK Female", "Kokoro Studio", SpeechPackId.TTS_KOKORO, speakerId = 8),
            VoicePackOption("kokoro_bm_george", "George · UK Male", "Kokoro Studio", SpeechPackId.TTS_KOKORO, speakerId = 9),
            VoicePackOption("kokoro_bm_lewis", "Lewis · UK Male", "Kokoro Studio", SpeechPackId.TTS_KOKORO, speakerId = 10),
        )
    }
}
