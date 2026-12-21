package ebuka.vidplayer.feature.library.impl

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.FileCopy
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import ebuka.vidplayer.core.model.DuplicateMatchKind
import ebuka.vidplayer.core.model.DuplicateScanProgress
import ebuka.vidplayer.core.model.DuplicateVideoGroup
import ebuka.vidplayer.core.model.VideoFormats
import ebuka.vidplayer.core.model.VideoItem
import java.io.File

data class DuplicatesUiState(
    val groups: List<DuplicateVideoGroup> = emptyList(),
    val progress: DuplicateScanProgress = DuplicateScanProgress(),
    val filterKind: DuplicateMatchKind? = null,
    val selectedIds: Set<String> = emptySet(),
    val hasScanned: Boolean = false,
) {
    val filteredGroups: List<DuplicateVideoGroup>
        get() = if (filterKind == null) groups else groups.filter { it.kind == filterKind }

    val totalReclaimableBytes: Long
        get() = groups.sumOf { it.reclaimableBytes }

    val selectedBytes: Long
        get() {
            if (selectedIds.isEmpty()) return 0L
            val seen = HashSet<String>()
            var total = 0L
            for (group in groups) {
                for (video in group.videos) {
                    if (video.id in selectedIds && seen.add(video.id)) {
                        total += video.sizeBytes.coerceAtLeast(0L)
                    }
                }
            }
            return total
        }

    val exactCount: Int get() = groups.count { it.kind == DuplicateMatchKind.EXACT }
    val reencodeCount: Int get() = groups.count { it.kind == DuplicateMatchKind.REENCODE }
    val clipCount: Int get() = groups.count { it.kind == DuplicateMatchKind.TRIMMED_CLIP }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DuplicatesSheet(
    state: DuplicatesUiState,
    onRescan: () -> Unit,
    onSelectFilter: (DuplicateMatchKind?) -> Unit,
    onToggleSelectVideo: (String) -> Unit,
    onSelectAllExact: () -> Unit,
    onClearSelection: () -> Unit,
    onDeleteSelected: () -> Unit,
    onPlayVideo: (VideoItem) -> Unit,
    onEnsureThumbnail: (VideoItem) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showConfirmDelete by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (!state.hasScanned && !state.progress.isScanning) {
            onRescan()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        sheetMaxWidth = 680.dp,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 680.dp),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FileCopy,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = "Duplicate Finder",
                            style = MaterialTheme.typography.headlineSmall,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        IconButton(
                            onClick = onRescan,
                            enabled = !state.progress.isScanning,
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Rescan duplicates")
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close")
                        }
                    }
                }
            }

            if (state.progress.isScanning) {
                item(key = "progress") {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = state.progress.stageLabel.ifEmpty { "Scanning library…" },
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                if (state.progress.total > 0) {
                                    Text(
                                        text = "${state.progress.processed}/${state.progress.total}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                            if (state.progress.total > 0) {
                                LinearProgressIndicator(
                                    progress = { state.progress.fraction },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(CircleShape),
                                )
                            } else {
                                LinearProgressIndicator(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(CircleShape),
                                )
                            }
                        }
                    }
                }
            }

            if (state.groups.isNotEmpty()) {
                item(key = "banner") {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column {
                                    Text(
                                        text = "${VideoFormats.formatBytes(state.totalReclaimableBytes)} reclaimable",
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = "${state.groups.size} group(s) · ${state.exactCount} exact · ${state.reencodeCount} re-encode · ${state.clipCount} clip",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (state.exactCount > 0) {
                                    FilledTonalButton(
                                        onClick = onSelectAllExact,
                                        shape = CircleShape,
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                    ) {
                                        Icon(
                                            Icons.Rounded.DoneAll,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text("Select Exact", maxLines = 1)
                                    }
                                }
                                if (state.selectedIds.isNotEmpty()) {
                                    TextButton(onClick = onClearSelection) {
                                        Text("Clear")
                                    }
                                }
                                Spacer(Modifier.weight(1f))
                                Button(
                                    onClick = { showConfirmDelete = true },
                                    enabled = state.selectedIds.isNotEmpty() && !state.progress.isScanning,
                                    shape = CircleShape,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.error,
                                        contentColor = MaterialTheme.colorScheme.onError,
                                    ),
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.DeleteOutline,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = if (state.selectedIds.isEmpty()) {
                                            "Delete"
                                        } else {
                                            "Delete ${state.selectedIds.size} (${VideoFormats.formatBytes(state.selectedBytes)})"
                                        },
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }

                item(key = "filters") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip(
                            selected = state.filterKind == null,
                            onClick = { onSelectFilter(null) },
                            label = { Text("All (${state.groups.size})") },
                        )
                        FilterChip(
                            selected = state.filterKind == DuplicateMatchKind.EXACT,
                            onClick = { onSelectFilter(DuplicateMatchKind.EXACT) },
                            label = { Text("Exact (${state.exactCount})") },
                        )
                        FilterChip(
                            selected = state.filterKind == DuplicateMatchKind.REENCODE,
                            onClick = { onSelectFilter(DuplicateMatchKind.REENCODE) },
                            label = { Text("Re-encodes (${state.reencodeCount})") },
                        )
                        FilterChip(
                            selected = state.filterKind == DuplicateMatchKind.TRIMMED_CLIP,
                            onClick = { onSelectFilter(DuplicateMatchKind.TRIMMED_CLIP) },
                            label = { Text("Shorter Clips (${state.clipCount})") },
                        )
                    }
                }

                items(state.filteredGroups, key = { it.groupKey }) { group ->
                    DuplicateGroupCard(
                        group = group,
                        selectedIds = state.selectedIds,
                        onToggleSelectVideo = onToggleSelectVideo,
                        onPlayVideo = onPlayVideo,
                        onEnsureThumbnail = onEnsureThumbnail,
                    )
                }
            } else if (!state.progress.isScanning && state.hasScanned) {
                item(key = "empty") {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(44.dp),
                            )
                            Text(
                                text = "Library is spotless",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = "No exact file copies, visual re-encodes, or trimmed clips were found.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(4.dp))
                            FilledTonalButton(onClick = onRescan, shape = CircleShape) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Scan again")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showConfirmDelete) {
        AlertDialog(
            onDismissRequest = { showConfirmDelete = false },
            shape = RoundedCornerShape(28.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            title = { Text("Delete ${state.selectedIds.size} duplicate file(s)?") },
            text = {
                Text(
                    text = "This permanently deletes ${state.selectedIds.size} selected video(s) and frees ${VideoFormats.formatBytes(state.selectedBytes)}. Your kept copies will remain untouched.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmDelete = false
                        onDeleteSelected()
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmDelete = false }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun DuplicateGroupCard(
    group: DuplicateVideoGroup,
    selectedIds: Set<String>,
    onToggleSelectVideo: (String) -> Unit,
    onPlayVideo: (VideoItem) -> Unit,
    onEnsureThumbnail: (VideoItem) -> Unit,
) {
    val badgeBg = when (group.kind) {
        DuplicateMatchKind.EXACT -> MaterialTheme.colorScheme.primaryContainer
        DuplicateMatchKind.REENCODE -> MaterialTheme.colorScheme.tertiaryContainer
        DuplicateMatchKind.TRIMMED_CLIP -> MaterialTheme.colorScheme.secondaryContainer
    }
    val badgeFg = when (group.kind) {
        DuplicateMatchKind.EXACT -> MaterialTheme.colorScheme.onPrimaryContainer
        DuplicateMatchKind.REENCODE -> MaterialTheme.colorScheme.onTertiaryContainer
        DuplicateMatchKind.TRIMMED_CLIP -> MaterialTheme.colorScheme.onSecondaryContainer
    }
    val badgeIcon = when (group.kind) {
        DuplicateMatchKind.EXACT -> Icons.Rounded.Verified
        DuplicateMatchKind.REENCODE -> Icons.Rounded.VideoFile
        DuplicateMatchKind.TRIMMED_CLIP -> Icons.Rounded.ContentCut
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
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
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = CircleShape,
                    color = badgeBg,
                    contentColor = badgeFg,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(badgeIcon, contentDescription = null, modifier = Modifier.size(14.dp))
                        Text(
                            text = buildString {
                                append(group.kind.badgeLabel)
                                group.similarityPercent?.let { append(" · $it%") }
                            },
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
                Text(
                    text = "Save ${VideoFormats.formatBytes(group.reclaimableBytes)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            group.videos.forEachIndexed { idx, video ->
                val isKeeper = video.id == group.recommendedKeeperId
                val isSelected = video.id in selectedIds
                LaunchedEffect(video.id, video.thumbnailPath) {
                    if (video.thumbnailPath == null) {
                        onEnsureThumbnail(video)
                    }
                }
                if (idx > 0) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onToggleSelectVideo(video.id) }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Checkbox(
                        checked = isSelected,
                        onCheckedChange = { onToggleSelectVideo(video.id) },
                    )
                    val thumbModel = remember(video.thumbnailPath, video.uri) {
                        val p = video.thumbnailPath
                        when {
                            p == null -> video.uri
                            p.startsWith("http://") || p.startsWith("https://") -> p
                            else -> File(p)
                        }
                    }
                    Box(
                        modifier = Modifier
                            .width(88.dp)
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                    ) {
                        AsyncImage(
                            model = thumbModel,
                            contentDescription = video.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        if (video.durationMs > 0L) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = Color(0xCC060A0F),
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(4.dp),
                            ) {
                                Text(
                                    text = VideoFormats.formatDurationMs(video.durationMs),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                                )
                            }
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = video.title,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (video.isFavorite) {
                                Icon(
                                    Icons.Rounded.Star,
                                    contentDescription = "Favorite",
                                    tint = Color(0xFFFFCA62),
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                        if (isKeeper) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                contentColor = MaterialTheme.colorScheme.primary,
                            ) {
                                Text(
                                    text = if (group.kind == DuplicateMatchKind.TRIMMED_CLIP) "Keep · Full Video" else "Keep · Best Quality",
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                )
                            }
                        }
                        Text(
                            text = buildString {
                                append(VideoFormats.formatBytes(video.sizeBytes))
                                if (video.extension.isNotBlank()) {
                                    append(" · ${video.extension.uppercase()}")
                                }
                                val folder = video.folderPath.ifEmpty { "Root" }
                                append(" · $folder")
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    FilledTonalIconButton(
                        onClick = { onPlayVideo(video) },
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            Icons.Rounded.PlayArrow,
                            contentDescription = "Play ${video.title}",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}
