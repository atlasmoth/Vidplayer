package ebuka.vidplayer.feature.player.impl

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ClosedCaptionDisabled
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.text.Cue
import ebuka.vidplayer.core.model.AudioTrackOption
import ebuka.vidplayer.core.model.RemoteSubtitleResult
import ebuka.vidplayer.core.model.SpeechPackId
import ebuka.vidplayer.core.model.SpeechPackState
import ebuka.vidplayer.core.model.SpeechPackStatus
import ebuka.vidplayer.core.model.SubtitleGenerationState
import ebuka.vidplayer.core.model.SubtitleStyleConfig
import ebuka.vidplayer.core.model.SubtitleTrackOption
import ebuka.vidplayer.core.model.VoicePackOption
import kotlin.math.roundToInt

@Composable
fun SubtitleOverlay(
    cues: List<Cue>,
    controlsVisible: Boolean,
    isInPip: Boolean,
    styleConfig: SubtitleStyleConfig = SubtitleStyleConfig(),
    modifier: Modifier = Modifier,
) {
    if (cues.isEmpty()) return

    val baseMargin = styleConfig.bottomMarginDp.coerceIn(8, 96)
    val bottomPadding by animateDpAsState(
        targetValue = when {
            isInPip -> 8.dp
            controlsVisible -> maxOf(118, baseMargin + 90).dp
            else -> baseMargin.dp
        },
        label = "subtitleBottomPadding",
    )

    val fontSizeSp = if (isInPip) 11f else (18f * styleConfig.fontScale.coerceIn(0.75f, 1.8f))
    val bgAlpha = styleConfig.backgroundOpacity.coerceIn(0f, 1f)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = if (isInPip) 10.dp else 32.dp)
            .padding(bottom = bottomPadding),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        cues.forEach { cue ->
            val bitmap = cue.bitmap
            val text = cue.text?.toString()?.trim()
            if (bitmap != null && !bitmap.isRecycled) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .widthIn(max = 640.dp)
                        .heightIn(max = 140.dp),
                )
            } else if (!text.isNullOrEmpty()) {
                Box(
                    modifier = Modifier
                        .widthIn(max = 780.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF05080C).copy(alpha = bgAlpha))
                        .padding(
                            horizontal = if (isInPip) 8.dp else 14.dp,
                            vertical = if (isInPip) 3.dp else 6.dp,
                        ),
                ) {
                    Text(
                        text = text,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = fontSizeSp.sp,
                            lineHeight = (fontSizeSp * 1.33f).sp,
                            fontWeight = FontWeight.Medium,
                            shadow = Shadow(
                                color = Color.Black,
                                offset = Offset(0f, 1.5f),
                                blurRadius = 4f,
                            ),
                        ),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrackSelectorSheet(
    videoTitle: String = "",
    audioTracks: List<AudioTrackOption>,
    subtitleTracks: List<SubtitleTrackOption>,
    subtitlesDisabled: Boolean,
    subtitleStyle: SubtitleStyleConfig,
    onlineSubtitles: List<RemoteSubtitleResult> = emptyList(),
    isSearchingSubtitles: Boolean = false,
    subtitleSearchError: String? = null,
    speechPacks: Map<SpeechPackId, SpeechPackState> = emptyMap(),
    availableVoices: List<VoicePackOption> = emptyList(),
    subtitleGenerationState: SubtitleGenerationState = SubtitleGenerationState(),
    aiDubEnabled: Boolean = false,
    aiDubVoiceId: String = "",
    onSelectAudio: (groupIndex: Int, trackIndex: Int) -> Unit,
    onSelectSubtitle: (groupIndex: Int?, trackIndex: Int?) -> Unit,
    onPickExternalSubtitle: () -> Unit,
    onGenerateOfflineSubtitles: () -> Unit = {},
    onDownloadSpeechPack: (SpeechPackId) -> Unit = {},
    onCancelSpeechPackDownload: (SpeechPackId) -> Unit = {},
    onToggleAiDub: (Boolean) -> Unit = {},
    onSelectAiDubVoice: (String) -> Unit = {},
    onCloneCustomVoice: () -> Unit = {},
    onSearchOnlineSubtitles: (String) -> Unit = {},
    onDownloadOnlineSubtitle: (RemoteSubtitleResult) -> Unit = {},
    onSubtitleFontScaleChange: (Float) -> Unit,
    onSubtitleBgOpacityChange: (Float) -> Unit,
    onSubtitleBottomMarginChange: (Int) -> Unit,
    onAdjustSubtitleDelay: (Long) -> Unit,
    onResetSubtitleDelay: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var searchQuery by remember(videoTitle) { mutableStateOf(videoTitle) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        sheetMaxWidth = 560.dp,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 580.dp),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Text(
                    text = "Audio & Subtitles",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            item {
                SectionHeader(
                    icon = Icons.Rounded.Audiotrack,
                    title = "AUDIO TRACKS (${audioTracks.size})",
                )
            }

            if (audioTracks.isEmpty()) {
                item {
                    Text(
                        text = "No selectable audio tracks found for this video.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 4.dp),
                    )
                }
            } else {
                items(
                    items = audioTracks,
                    key = { "audio_${it.groupIndex}_${it.trackIndex}" },
                ) { track ->
                    TrackOptionRow(
                        label = track.label,
                        details = track.details,
                        selected = track.isSelected,
                        onClick = {
                            onSelectAudio(track.groupIndex, track.trackIndex)
                            onDismiss()
                        },
                    )
                }
            }

            item {
                Spacer(Modifier.height(4.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    SectionHeader(
                        icon = Icons.Rounded.Subtitles,
                        title = "SUBTITLES (${subtitleTracks.size})",
                    )
                    FilledTonalButton(
                        onClick = onPickExternalSubtitle,
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    ) {
                        Icon(Icons.Rounded.FileOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Load file")
                    }
                }
            }

            item(key = "subtitle_off") {
                TrackOptionRow(
                    label = "Off",
                    details = "Disable subtitles",
                    selected = subtitlesDisabled || subtitleTracks.none { it.isSelected },
                    leadingIcon = Icons.Rounded.ClosedCaptionDisabled,
                    onClick = {
                        onSelectSubtitle(null, null)
                        onDismiss()
                    },
                )
            }

            items(
                items = subtitleTracks,
                key = { "sub_${it.groupIndex}_${it.trackIndex}" },
            ) { track ->
                TrackOptionRow(
                    label = track.label,
                    details = track.details,
                    selected = !subtitlesDisabled && track.isSelected,
                    onClick = {
                        onSelectSubtitle(track.groupIndex, track.trackIndex)
                        onDismiss()
                    },
                )
            }

            item(key = "offline_ai_subtitles") {
                val sttState = speechPacks[SpeechPackId.STT_MOONSHINE] ?: SpeechPackState(SpeechPackId.STT_MOONSHINE)
                Spacer(Modifier.height(4.dp))
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.28f),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "Offline AI Subtitles & Quote Search",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        when {
                            subtitleGenerationState.isGenerating -> {
                                Text(
                                    text = subtitleGenerationState.statusLabel ?: "Transcribing audio offline…",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                LinearProgressIndicator(
                                    progress = { subtitleGenerationState.progressFraction },
                                    modifier = Modifier.fillMaxWidth(),
                                    color = MaterialTheme.colorScheme.tertiary,
                                )
                            }
                            sttState.status == SpeechPackStatus.DOWNLOADING || sttState.status == SpeechPackStatus.EXTRACTING -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = if (sttState.status == SpeechPackStatus.EXTRACTING) "Extracting Moonshine…" else "Downloading Moonshine (${(sttState.progress * 100).roundToInt()}%)…",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                    TextButton(onClick = { onCancelSpeechPackDownload(SpeechPackId.STT_MOONSHINE) }) {
                                        Text("Cancel")
                                    }
                                }
                                LinearProgressIndicator(
                                    progress = { sttState.progress },
                                    modifier = Modifier.fillMaxWidth(),
                                    color = MaterialTheme.colorScheme.tertiary,
                                )
                            }
                            sttState.status == SpeechPackStatus.READY -> {
                                Button(
                                    onClick = onGenerateOfflineSubtitles,
                                    shape = CircleShape,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Icon(Icons.Rounded.Mic, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Generate offline subtitles for this video")
                                }
                            }
                            else -> {
                                Text(
                                    text = "Transcribe any video offline with Moonshine (28 MB) & index spoken quotes for instant search.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                FilledTonalButton(
                                    onClick = { onDownloadSpeechPack(SpeechPackId.STT_MOONSHINE) },
                                    shape = CircleShape,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Download Moonshine STT (28 MB)")
                                }
                            }
                        }
                        if (!subtitleGenerationState.errorMessage.isNullOrBlank()) {
                            Text(
                                text = subtitleGenerationState.errorMessage!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }

            item(key = "ai_voice_dubbing") {
                val pocketState = speechPacks[SpeechPackId.TTS_POCKET] ?: SpeechPackState(SpeechPackId.TTS_POCKET)
                val kokoroState = speechPacks[SpeechPackId.TTS_KOKORO] ?: SpeechPackState(SpeechPackId.TTS_KOKORO)
                Spacer(Modifier.height(4.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(Modifier.height(8.dp))
                SectionHeader(
                    icon = Icons.Rounded.RecordVoiceOver,
                    title = "OFFLINE AI DUBBING & VOICE PACKS",
                )
                Spacer(Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text("Live AI subtitle dubbing", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "Ducks original audio and speaks active subtitles offline",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = aiDubEnabled,
                                onCheckedChange = onToggleAiDub,
                            )
                        }

                        if (availableVoices.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                availableVoices.forEach { voice ->
                                    FilterChip(
                                        selected = aiDubVoiceId == voice.id,
                                        onClick = { onSelectAiDubVoice(voice.id) },
                                        label = { Text(voice.displayName, maxLines = 1) },
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            when (pocketState.status) {
                                SpeechPackStatus.READY -> {
                                    FilledTonalButton(
                                        onClick = onCloneCustomVoice,
                                        shape = CircleShape,
                                        modifier = Modifier.weight(1f),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                    ) {
                                        Icon(Icons.Rounded.Mic, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Clone voice", maxLines = 1)
                                    }
                                }
                                SpeechPackStatus.DOWNLOADING, SpeechPackStatus.EXTRACTING -> {
                                    FilledTonalButton(
                                        onClick = { onCancelSpeechPackDownload(SpeechPackId.TTS_POCKET) },
                                        shape = CircleShape,
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Pocket ${(pocketState.progress * 100).roundToInt()}%", maxLines = 1)
                                    }
                                }
                                else -> {
                                    FilledTonalButton(
                                        onClick = { onDownloadSpeechPack(SpeechPackId.TTS_POCKET) },
                                        shape = CircleShape,
                                        modifier = Modifier.weight(1f),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                    ) {
                                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Pocket TTS (93M)", maxLines = 1)
                                    }
                                }
                            }

                            when (kokoroState.status) {
                                SpeechPackStatus.READY -> {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                            horizontalArrangement = Arrangement.Center,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("11 Kokoro voices", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                                        }
                                    }
                                }
                                SpeechPackStatus.DOWNLOADING, SpeechPackStatus.EXTRACTING -> {
                                    FilledTonalButton(
                                        onClick = { onCancelSpeechPackDownload(SpeechPackId.TTS_KOKORO) },
                                        shape = CircleShape,
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Kokoro ${(kokoroState.progress * 100).roundToInt()}%", maxLines = 1)
                                    }
                                }
                                else -> {
                                    FilledTonalButton(
                                        onClick = { onDownloadSpeechPack(SpeechPackId.TTS_KOKORO) },
                                        shape = CircleShape,
                                        modifier = Modifier.weight(1f),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                    ) {
                                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Kokoro 11 (98M)", maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item(key = "online_subtitles") {
                Spacer(Modifier.height(4.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(Modifier.height(8.dp))
                SectionHeader(
                    icon = Icons.Rounded.CloudDownload,
                    title = "SEARCH ONLINE SUBTITLES",
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        singleLine = true,
                        label = { Text("Title") },
                        modifier = Modifier.weight(1f),
                    )
                    FilledTonalButton(
                        onClick = { onSearchOnlineSubtitles(searchQuery) },
                        enabled = !isSearchingSubtitles && searchQuery.isNotBlank(),
                        shape = CircleShape,
                    ) {
                        if (isSearchingSubtitles) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                    }
                }
                if (subtitleSearchError != null) {
                    Text(
                        text = subtitleSearchError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }

            items(
                items = onlineSubtitles,
                key = { "online_${it.id}" },
            ) { result ->
                TrackOptionRow(
                    label = result.fileName,
                    details = "${result.language} · ${result.provider}",
                    selected = false,
                    leadingIcon = Icons.Rounded.CloudDownload,
                    onClick = {
                        onDownloadOnlineSubtitle(result)
                        onDismiss()
                    },
                )
            }

            item(key = "subtitle_style") {
                Spacer(Modifier.height(4.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(Modifier.height(8.dp))
                SectionHeader(
                    icon = Icons.Rounded.TextFields,
                    title = "SUBTITLE STYLE & SYNC",
                )
                Spacer(Modifier.height(8.dp))
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Font size", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "${(subtitleStyle.fontScale * 100).roundToInt()}%",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Slider(
                            value = subtitleStyle.fontScale,
                            onValueChange = onSubtitleFontScaleChange,
                            valueRange = 0.75f..1.8f,
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Background opacity", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "${(subtitleStyle.backgroundOpacity * 100).roundToInt()}%",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Slider(
                            value = subtitleStyle.backgroundOpacity,
                            onValueChange = onSubtitleBgOpacityChange,
                            valueRange = 0f..1f,
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Vertical height", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "${subtitleStyle.bottomMarginDp} dp",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Slider(
                            value = subtitleStyle.bottomMarginDp.toFloat(),
                            onValueChange = { onSubtitleBottomMarginChange(it.roundToInt()) },
                            valueRange = 8f..96f,
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column {
                                Text("Subtitle delay", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "+${subtitleStyle.delayMs} ms",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                FilledTonalIconButton(
                                    onClick = { onAdjustSubtitleDelay(-100L) },
                                    modifier = Modifier.size(36.dp),
                                ) {
                                    Icon(Icons.Rounded.Remove, contentDescription = "-100ms")
                                }
                                TextButton(onClick = onResetSubtitleDelay) {
                                    Text("Reset")
                                }
                                FilledTonalIconButton(
                                    onClick = { onAdjustSubtitleDelay(100L) },
                                    modifier = Modifier.size(36.dp),
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = "+100ms")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun TrackOptionRow(
    label: String,
    details: String,
    selected: Boolean,
    leadingIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    onClick: () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        border = BorderStroke(
            1.dp,
            if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
            else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = if (selected) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (details.isNotBlank()) {
                    Text(
                        text = details,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f)
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "Selected",
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}
