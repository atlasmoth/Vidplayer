package ebuka.vidplayer.feature.player.impl

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.FolderSpecial
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Rotate90DegreesCw
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Splitscreen
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ebuka.vidplayer.core.model.AbLoopState
import ebuka.vidplayer.core.model.CastDeviceOption
import ebuka.vidplayer.core.model.ChapterMarker
import ebuka.vidplayer.core.model.ClipExportState
import ebuka.vidplayer.core.model.EqualizerBandState
import ebuka.vidplayer.core.model.EqualizerPreset
import ebuka.vidplayer.core.model.PictureFilterConfig
import ebuka.vidplayer.core.model.SleepTimerMode
import ebuka.vidplayer.core.model.VideoBookmark
import ebuka.vidplayer.core.model.VideoFormats
import ebuka.vidplayer.core.model.VideoItem
import ebuka.vidplayer.core.model.VideoTransformState
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerToolsSheet(
    positionMs: Long,
    abLoop: AbLoopState,
    clipExportState: ClipExportState,
    audioBoostPercent: Int,
    audioOffsetMs: Long,
    eqPreset: EqualizerPreset,
    eqBands: List<EqualizerBandState>,
    pictureConfig: PictureFilterConfig,
    bookmarks: List<VideoBookmark>,
    skipSilenceEnabled: Boolean = false,
    filmstripScrubEnabled: Boolean = true,
    videoTransform: VideoTransformState = VideoTransformState(),
    hasFolderProfile: Boolean = false,
    dualVideo: VideoItem? = null,
    dualSyncEnabled: Boolean = true,
    dualAudioFocus: Int = 0,
    queueVideos: List<VideoItem> = emptyList(),
    backgroundAudioEnabled: Boolean,
    sleepTimerMode: SleepTimerMode,
    sleepTimerRemainingMs: Long?,
    chapters: List<ChapterMarker>,
    onStepFrameBack: () -> Unit,
    onStepFrameForward: () -> Unit,
    onCaptureFrame: () -> Unit,
    onFindSimilarScene: () -> Unit = {},
    onHandoffToLan: () -> Unit = {},
    onAddBookmark: (String) -> Unit,
    onJumpToBookmark: (VideoBookmark) -> Unit,
    onDeleteBookmark: (String) -> Unit,
    onRotateClockwise: () -> Unit = {},
    onToggleFlipH: () -> Unit = {},
    onToggleFlipV: () -> Unit = {},
    onResetTransform: () -> Unit = {},
    onToggleSkipSilence: (Boolean) -> Unit = {},
    onToggleFilmstripScrub: (Boolean) -> Unit = {},
    onSaveFolderProfile: () -> Unit = {},
    onClearFolderProfile: () -> Unit = {},
    onOpenDualVideo: (VideoItem) -> Unit = {},
    onCloseDualVideo: () -> Unit = {},
    onToggleDualSync: () -> Unit = {},
    onCycleDualAudioFocus: () -> Unit = {},
    onSetPointA: () -> Unit,
    onSetPointB: () -> Unit,
    onClearAbLoop: () -> Unit,
    onExportClip: () -> Unit,
    onCancelExport: () -> Unit,
    onAudioBoostChange: (Int) -> Unit,
    onAdjustAudioOffset: (Long) -> Unit,
    onResetAudioOffset: () -> Unit,
    onSelectEqPreset: (EqualizerPreset) -> Unit,
    onEqBandChange: (bandIndex: Int, levelMb: Int) -> Unit,
    onPictureConfigChange: (PictureFilterConfig) -> Unit,
    onResetPictureConfig: () -> Unit,
    onBackgroundAudioChange: (Boolean) -> Unit,
    onSleepTimerSelect: (SleepTimerMode) -> Unit,
    onJumpToChapter: (ChapterMarker) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var bookmarkDraftLabel by remember { mutableStateOf("") }
    var showDualPicker by remember { mutableStateOf(false) }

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
                .heightIn(max = 620.dp),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    text = "Player Tools",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }

            item {
                ToolSectionHeader(icon = Icons.Rounded.CameraAlt, title = "FRAME STEP & SNAPSHOT")
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilledTonalButton(
                        onClick = onStepFrameBack,
                        modifier = Modifier.weight(1f),
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    ) {
                        Icon(Icons.Rounded.SkipPrevious, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("−1 Fr", maxLines = 1)
                    }
                    FilledTonalButton(
                        onClick = onStepFrameForward,
                        modifier = Modifier.weight(1f),
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    ) {
                        Text("+1 Fr", maxLines = 1)
                        Spacer(Modifier.width(4.dp))
                        Icon(Icons.Rounded.SkipNext, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Button(
                        onClick = {
                            onCaptureFrame()
                            onDismiss()
                        },
                        modifier = Modifier.weight(1.25f),
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Capture", maxLines = 1)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onFindSimilarScene()
                        },
                        modifier = Modifier.weight(1f),
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Similar scenes", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = {
                            onHandoffToLan()
                            onDismiss()
                        },
                        modifier = Modifier.weight(1f),
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    ) {
                        Icon(Icons.Rounded.CastConnected, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("LAN handoff", maxLines = 1)
                    }
                }
            }

            item {
                ToolSectionHeader(icon = Icons.Rounded.Rotate90DegreesCw, title = "ROTATION, MIRROR & DUAL VIEW")
                Spacer(Modifier.height(6.dp))
                Surface(
                    shape = MaterialTheme.shapes.large,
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
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilledTonalButton(
                                onClick = onRotateClockwise,
                                modifier = Modifier.weight(1f),
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                            ) {
                                Icon(Icons.Rounded.Rotate90DegreesCw, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("${videoTransform.rotationDegrees}°", maxLines = 1)
                            }
                            FilledTonalButton(
                                onClick = onToggleFlipH,
                                modifier = Modifier.weight(1f),
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                            ) {
                                Icon(Icons.Rounded.Flip, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Flip H", maxLines = 1)
                            }
                            FilledTonalButton(
                                onClick = onToggleFlipV,
                                modifier = Modifier.weight(1f),
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                            ) {
                                Text("Flip V", maxLines = 1)
                            }
                            if (!videoTransform.isDefault) {
                                TextButton(onClick = onResetTransform) {
                                    Text("Reset")
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        if (dualVideo != null) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = "Dual video: ${dualVideo.title}",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    val audioLabel = when (dualAudioFocus) {
                                        0 -> "Audio: Left"
                                        1 -> "Audio: Right"
                                        else -> "Audio: Both"
                                    }
                                    FilledTonalButton(
                                        onClick = onCycleDualAudioFocus,
                                        modifier = Modifier.weight(1f),
                                        shape = CircleShape,
                                    ) {
                                        Text(audioLabel, maxLines = 1)
                                    }
                                    FilterChip(
                                        selected = dualSyncEnabled,
                                        onClick = onToggleDualSync,
                                        label = { Text("Sync") },
                                    )
                                    OutlinedButton(
                                        onClick = onCloseDualVideo,
                                        shape = CircleShape,
                                    ) {
                                        Text("Close")
                                    }
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Side-by-side dual video", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = "Play two videos simultaneously with audio focus",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                FilledTonalButton(
                                    onClick = { showDualPicker = !showDualPicker },
                                    shape = CircleShape,
                                ) {
                                    Icon(Icons.Rounded.Splitscreen, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Compare")
                                }
                            }
                            if (showDualPicker) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    queueVideos.take(8).forEach { candidate ->
                                        Surface(
                                            shape = MaterialTheme.shapes.small,
                                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(MaterialTheme.shapes.small)
                                                .clickable {
                                                    onOpenDualVideo(candidate)
                                                    showDualPicker = false
                                                    onDismiss()
                                                },
                                        ) {
                                            Text(
                                                text = candidate.title,
                                                style = MaterialTheme.typography.bodySmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                ToolSectionHeader(icon = Icons.Rounded.GraphicEq, title = "SMART PLAYBACK & FOLDER PROFILE")
                Spacer(Modifier.height(6.dp))
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Skip silence", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "Automatically fast-forward dead air & pauses",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(checked = skipSilenceEnabled, onCheckedChange = onToggleSkipSilence)
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("5-frame filmstrip scrubber", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "Show storyboard strip while scrubbing timeline",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(checked = filmstripScrubEnabled, onCheckedChange = onToggleFilmstripScrub)
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilledTonalButton(
                                onClick = onSaveFolderProfile,
                                modifier = Modifier.weight(1f),
                                shape = CircleShape,
                            ) {
                                Icon(Icons.Rounded.FolderSpecial, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (hasFolderProfile) "Update folder profile" else "Save folder profile", maxLines = 1)
                            }
                            if (hasFolderProfile) {
                                OutlinedButton(
                                    onClick = onClearFolderProfile,
                                    shape = CircleShape,
                                ) {
                                    Text("Clear")
                                }
                            }
                        }
                    }
                }
            }

            item {
                ToolSectionHeader(icon = Icons.Rounded.BookmarkAdd, title = "SCENE BOOKMARKS (${bookmarks.size})")
                Spacer(Modifier.height(6.dp))
                Surface(
                    shape = MaterialTheme.shapes.large,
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
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = bookmarkDraftLabel,
                                onValueChange = { bookmarkDraftLabel = it },
                                label = { Text("Label at ${VideoFormats.formatDurationMs(positionMs)}") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            Button(
                                onClick = {
                                    onAddBookmark(bookmarkDraftLabel)
                                    bookmarkDraftLabel = ""
                                },
                                shape = CircleShape,
                            ) {
                                Text("Save")
                            }
                        }
                        bookmarks.forEach { bm ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(MaterialTheme.shapes.small)
                                    .clickable {
                                        onJumpToBookmark(bm)
                                        onDismiss()
                                    }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = VideoFormats.formatDurationMs(bm.positionMs),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = bm.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(
                                    onClick = { onDeleteBookmark(bm.id) },
                                    modifier = Modifier.size(30.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.DeleteOutline,
                                        contentDescription = "Delete bookmark",
                                        modifier = Modifier.size(16.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                ToolSectionHeader(icon = Icons.Rounded.AutoAwesome, title = "PICTURE & AMBIENT GLOW")
                Spacer(Modifier.height(6.dp))
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Theater ambient glow", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "Subtle cinema backlight synced to video colors",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = pictureConfig.ambientGlowEnabled,
                                onCheckedChange = {
                                    onPictureConfigChange(pictureConfig.copy(ambientGlowEnabled = it))
                                },
                            )
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        PictureSliderRow(
                            label = "Brightness",
                            valueText = "${(pictureConfig.brightness * 100).roundToInt()}%",
                            value = pictureConfig.brightness,
                            range = -0.35f..0.35f,
                            onChange = { onPictureConfigChange(pictureConfig.copy(brightness = it)) },
                        )
                        PictureSliderRow(
                            label = "Contrast",
                            valueText = "${(pictureConfig.contrast * 100).roundToInt()}%",
                            value = pictureConfig.contrast,
                            range = 0.6f..1.5f,
                            onChange = { onPictureConfigChange(pictureConfig.copy(contrast = it)) },
                        )
                        PictureSliderRow(
                            label = "Saturation",
                            valueText = "${(pictureConfig.saturation * 100).roundToInt()}%",
                            value = pictureConfig.saturation,
                            range = 0f..1.8f,
                            onChange = { onPictureConfigChange(pictureConfig.copy(saturation = it)) },
                        )
                        PictureSliderRow(
                            label = "Warmth / Night shift",
                            valueText = "${(pictureConfig.warmth * 100).roundToInt()}%",
                            value = pictureConfig.warmth,
                            range = -0.35f..0.35f,
                            onChange = { onPictureConfigChange(pictureConfig.copy(warmth = it)) },
                        )

                        if (!pictureConfig.isDefault) {
                            TextButton(
                                onClick = onResetPictureConfig,
                                modifier = Modifier.align(Alignment.End),
                            ) {
                                Text("Reset picture")
                            }
                        }
                    }
                }
            }

            item {
                ToolSectionHeader(icon = Icons.Rounded.Equalizer, title = "EQUALIZER & NIGHT MODE")
                Spacer(Modifier.height(6.dp))
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            EqualizerPreset.entries.forEach { preset ->
                                FilterChip(
                                    selected = eqPreset == preset,
                                    onClick = { onSelectEqPreset(preset) },
                                    label = { Text(preset.label) },
                                )
                            }
                        }

                        if (eqPreset != EqualizerPreset.OFF && eqBands.isNotEmpty()) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            eqBands.forEach { band ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = band.freqLabel,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.width(50.dp),
                                    )
                                    Slider(
                                        value = band.levelMb.toFloat(),
                                        onValueChange = { onEqBandChange(band.index, it.roundToInt()) },
                                        valueRange = band.minMb.toFloat()..band.maxMb.toFloat(),
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        text = "${if (band.levelMb > 0) "+" else ""}${band.levelMb / 100}dB",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.width(42.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                ToolSectionHeader(icon = Icons.Rounded.Repeat, title = "A-B LOOP & CLIP EXPORT")
                Spacer(Modifier.height(6.dp))
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        val startMs = abLoop.startMs
                        val endMs = abLoop.endMs
                        val rangeLabel = when {
                            startMs != null && endMs != null && endMs > startMs ->
                                "${VideoFormats.formatDurationMs(startMs)} → ${VideoFormats.formatDurationMs(endMs)}"
                            startMs != null -> "A: ${VideoFormats.formatDurationMs(startMs)} · Set B to loop"
                            else -> "Mark A and B to loop a section or trim an exact clip"
                        }
                        Text(
                            text = rangeLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (abLoop.isActive) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilledTonalButton(
                                onClick = onSetPointA,
                                modifier = Modifier.weight(1f),
                                shape = CircleShape,
                            ) {
                                Text("Set A")
                            }
                            FilledTonalButton(
                                onClick = onSetPointB,
                                modifier = Modifier.weight(1f),
                                shape = CircleShape,
                            ) {
                                Text("Set B")
                            }
                            if (abLoop.startMs != null || abLoop.endMs != null) {
                                OutlinedButton(
                                    onClick = onClearAbLoop,
                                    shape = CircleShape,
                                ) {
                                    Text("Clear")
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        if (clipExportState.isExporting) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "Exporting MP4 clip (${clipExportState.progressPercent}%)",
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                    TextButton(onClick = onCancelExport) {
                                        Text("Cancel")
                                    }
                                }
                                LinearProgressIndicator(
                                    progress = { clipExportState.progressPercent / 100f },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (abLoop.isActive) "Export A-B loop" else "Export 15s clip",
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                    Text(
                                        text = "Saves MP4 to Movies/Vidplayer",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Button(
                                    onClick = onExportClip,
                                    shape = CircleShape,
                                ) {
                                    Icon(Icons.Rounded.ContentCut, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Export")
                                }
                            }
                        }
                    }
                }
            }

            item {
                ToolSectionHeader(icon = Icons.AutoMirrored.Rounded.VolumeUp, title = "AUDIO BOOST & SYNC")
                Spacer(Modifier.height(6.dp))
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Volume boost", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "$audioBoostPercent%",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (audioBoostPercent > 100) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Slider(
                            value = audioBoostPercent.toFloat(),
                            onValueChange = { onAudioBoostChange(it.roundToInt()) },
                            valueRange = 100f..200f,
                            steps = 9,
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column {
                                Text("Audio sync offset", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "${if (audioOffsetMs > 0) "+" else ""}${audioOffsetMs} ms",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                FilledTonalIconButton(
                                    onClick = { onAdjustAudioOffset(-50L) },
                                    modifier = Modifier.size(36.dp),
                                ) {
                                    Icon(Icons.Rounded.Remove, contentDescription = "-50ms")
                                }
                                TextButton(onClick = onResetAudioOffset) {
                                    Text("Reset")
                                }
                                FilledTonalIconButton(
                                    onClick = { onAdjustAudioOffset(50L) },
                                    modifier = Modifier.size(36.dp),
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = "+50ms")
                                }
                            }
                        }
                    }
                }
            }

            item {
                ToolSectionHeader(icon = Icons.Rounded.Headphones, title = "BACKGROUND AUDIO & SLEEP TIMER")
                Spacer(Modifier.height(6.dp))
                Surface(
                    shape = MaterialTheme.shapes.large,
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
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Background audio", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "Keep playing when switching apps or turning screen off",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Switch(
                                checked = backgroundAudioEnabled,
                                onCheckedChange = onBackgroundAudioChange,
                            )
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.Bedtime,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Text("Sleep timer", style = MaterialTheme.typography.titleSmall)
                            }
                            if (sleepTimerRemainingMs != null) {
                                Text(
                                    text = "${VideoFormats.formatDurationMs(sleepTimerRemainingMs)} left",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            } else if (sleepTimerMode == SleepTimerMode.END_OF_VIDEO) {
                                Text(
                                    text = "End of video",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            SleepTimerMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = sleepTimerMode == mode,
                                    onClick = { onSleepTimerSelect(mode) },
                                    label = { Text(mode.label) },
                                )
                            }
                        }
                    }
                }
            }

            if (chapters.isNotEmpty()) {
                item {
                    ToolSectionHeader(
                        icon = Icons.Rounded.Bookmarks,
                        title = "CHAPTERS (${chapters.size})",
                    )
                }

                itemsIndexed(
                    items = chapters,
                    key = { index, ch -> "ch_${index}_${ch.startMs}" },
                ) { index, chapter ->
                    val nextStart = chapters.getOrNull(index + 1)?.startMs ?: Long.MAX_VALUE
                    val isCurrent = positionMs >= chapter.startMs && positionMs < nextStart
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = if (isCurrent) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainer
                        },
                        border = BorderStroke(
                            1.dp,
                            if (isCurrent) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                            else MaterialTheme.colorScheme.outlineVariant,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.medium)
                            .clickable {
                                onJumpToChapter(chapter)
                                onDismiss()
                            },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = VideoFormats.formatDurationMs(chapter.startMs),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = chapter.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = if (isCurrent) MaterialTheme.colorScheme.onPrimaryContainer
                                else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (isCurrent) {
                                Icon(
                                    Icons.Rounded.CheckCircle,
                                    contentDescription = "Current chapter",
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CastDevicesSheet(
    devices: List<CastDeviceOption>,
    isCasting: Boolean,
    connectedDeviceName: String?,
    onStartDiscovery: () -> Unit,
    onStopDiscovery: () -> Unit,
    onSelectDevice: (String) -> Unit,
    onDisconnect: () -> Unit,
    onDismiss: () -> Unit,
) {
    DisposableEffect(Unit) {
        onStartDiscovery()
        onDispose { onStopDiscovery() }
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        sheetMaxWidth = 520.dp,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Cast to TV",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                )
            }

            Text(
                text = "Local, SD card, and USB videos stream automatically over your Wi-Fi network.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (isCasting && connectedDeviceName != null) {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            Icons.Rounded.CastConnected,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = connectedDeviceName,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            Text(
                                text = "Connected",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                            )
                        }
                        FilledTonalButton(
                            onClick = {
                                onDisconnect()
                                onDismiss()
                            },
                            shape = CircleShape,
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Stop")
                        }
                    }
                }
            }

            if (devices.isEmpty()) {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            Icons.Rounded.Cast,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(28.dp),
                        )
                        Text(
                            text = "Scanning for Cast devices...",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = "Make sure your Chromecast or Google TV is on the same Wi-Fi network.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                devices.forEach { device ->
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = if (device.isSelected) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainer
                        },
                        border = BorderStroke(
                            1.dp,
                            if (device.isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                            else MaterialTheme.colorScheme.outlineVariant,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.medium)
                            .clickable {
                                onSelectDevice(device.id)
                                onDismiss()
                            },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = if (device.isSelected) Icons.Rounded.CastConnected else Icons.Rounded.Cast,
                                contentDescription = null,
                                tint = if (device.isSelected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = device.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = device.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (device.isSelected) {
                                Icon(
                                    Icons.Rounded.CheckCircle,
                                    contentDescription = "Connected",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PictureSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, style = MaterialTheme.typography.titleSmall)
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
        )
    }
}

@Composable
private fun ToolSectionHeader(
    icon: ImageVector,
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
