package ebuka.vidplayer.feature.library.impl

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ebuka.vidplayer.core.model.LinkRemotePlaybackStateDto
import ebuka.vidplayer.core.model.VideoFormats
import ebuka.vidplayer.core.model.VidplayerLinkDiscoveredDevice
import ebuka.vidplayer.core.model.VidplayerLinkHostState
import ebuka.vidplayer.core.model.VidplayerLinkPairingParser
import ebuka.vidplayer.core.model.VidplayerLinkPeer
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VidplayerLinkSheet(
    hostState: VidplayerLinkHostState,
    pairedPeers: List<VidplayerLinkPeer>,
    discoveredDevices: List<VidplayerLinkDiscoveredDevice>,
    onToggleHost: (Boolean) -> Unit,
    onRegeneratePin: () -> Unit,
    onRevokeTokens: () -> Unit,
    onSetIncludeLockedVault: (Boolean) -> Unit,
    onStartDiscovery: () -> Unit,
    onStopDiscovery: () -> Unit,
    onPair: (url: String, pin: String, onResult: (Result<VidplayerLinkPeer>) -> Unit) -> Unit,
    onBrowsePeer: (VidplayerLinkPeer) -> Unit,
    onSyncPeer: (VidplayerLinkPeer) -> Unit,
    onUnpairPeer: (VidplayerLinkPeer) -> Unit,
    onFetchRemoteState: suspend (VidplayerLinkPeer) -> LinkRemotePlaybackStateDto?,
    onSendRemoteCommand: suspend (VidplayerLinkPeer, String, Double?) -> LinkRemotePlaybackStateDto?,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var manualUrl by remember { mutableStateOf("") }
    var pinInput by remember { mutableStateOf("") }
    var isPairing by remember { mutableStateOf(false) }
    var pairError by remember { mutableStateOf<String?>(null) }
    var copyFeedback by remember { mutableStateOf<String?>(null) }
    var selectedRemotePeer by remember(pairedPeers) {
        mutableStateOf(pairedPeers.firstOrNull())
    }
    var remoteState by remember { mutableStateOf(LinkRemotePlaybackStateDto()) }

    DisposableEffect(Unit) {
        onStartDiscovery()
        onDispose { onStopDiscovery() }
    }

    LaunchedEffect(selectedRemotePeer?.id) {
        val peer = selectedRemotePeer ?: run {
            remoteState = LinkRemotePlaybackStateDto()
            return@LaunchedEffect
        }
        while (isActive) {
            onFetchRemoteState(peer)?.let { remoteState = it }
            delay(1_200L)
        }
    }

    LaunchedEffect(copyFeedback) {
        if (copyFeedback != null) {
            delay(2_200L)
            copyFeedback = null
        }
    }

    val copyToClipboard: (String, String) -> Unit = { label, text ->
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText(label, text))
        copyFeedback = "Copied $label"
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Rounded.Lan,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                        Column {
                            Text(
                                text = "Vidplayer Link",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = copyFeedback ?: "Stream, AI-search, hand off & control Mac ↔ Android",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (copyFeedback != null) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close")
                    }
                }
            }

            // 1. Host This Device Card
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = "Host this device",
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                    Surface(
                                        shape = CircleShape,
                                        color = if (hostState.isRunning) Color(0x334CAF50) else MaterialTheme.colorScheme.surfaceContainerHigh,
                                    ) {
                                        Text(
                                            text = if (hostState.isRunning) "Live" else "Off",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (hostState.isRunning) Color(0xFF81C784) else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                                Text(
                                    text = "Let your Mac browse, stream, AI-search (EmbeddingGemma 2) & control playback here",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = hostState.isRunning,
                                onCheckedChange = onToggleHost,
                            )
                        }

                        hostState.errorMessage?.let { err ->
                            Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        }

                        if (hostState.isRunning) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Column {
                                            Text(
                                                text = "PAIRING PIN",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            Text(
                                                text = hostState.pairingPin,
                                                style = MaterialTheme.typography.headlineSmall.copy(
                                                    fontFamily = FontFamily.Monospace,
                                                    fontWeight = FontWeight.Bold,
                                                ),
                                                color = MaterialTheme.colorScheme.primary,
                                            )
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            FilledTonalButton(
                                                onClick = onRegeneratePin,
                                                shape = CircleShape,
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                            ) {
                                                Text("New PIN")
                                            }
                                            hostState.qrPayload?.let { payload ->
                                                FilledTonalIconButton(
                                                    onClick = { copyToClipboard("pairing link", payload) },
                                                ) {
                                                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy pairing link", modifier = Modifier.size(18.dp))
                                                }
                                            }
                                        }
                                    }

                                    hostState.lanUrl?.let { url ->
                                        LinkAddressRow("LAN Wi-Fi", url) { copyToClipboard("LAN URL", url) }
                                    }
                                    hostState.tailscaleUrl?.let { url ->
                                        LinkAddressRow("Tailscale", url) { copyToClipboard("Tailscale URL", url) }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "Expose locked vault folders",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Switch(
                                    checked = hostState.includeLockedVault,
                                    onCheckedChange = onSetIncludeLockedVault,
                                )
                            }

                            OutlinedButton(
                                onClick = onRevokeTokens,
                                shape = CircleShape,
                            ) {
                                Text("Revoke paired device tokens")
                            }
                        }
                    }
                }
            }

            // 2. Connect to Mac / Android Card
            item {
                val nearby = discoveredDevices.filter { it.name != hostState.deviceName }
                Surface(
                    shape = RoundedCornerShape(22.dp),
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
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "Connect to Mac or Android",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            IconButton(onClick = onStartDiscovery) {
                                Icon(Icons.Rounded.Refresh, contentDescription = "Rescan Wi-Fi")
                            }
                        }

                        if (nearby.isNotEmpty()) {
                            Text(
                                text = "Found on Wi-Fi",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            nearby.forEach { dev ->
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(dev.name, style = MaterialTheme.typography.titleSmall)
                                            Text(
                                                dev.baseUrl,
                                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        FilledTonalButton(
                                            onClick = { manualUrl = dev.baseUrl },
                                            shape = CircleShape,
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                        ) {
                                            Text("Select")
                                        }
                                    }
                                }
                            }
                        }

                        OutlinedTextField(
                            value = manualUrl,
                            onValueChange = { raw ->
                                val parsed = VidplayerLinkPairingParser.parse(raw)
                                if (parsed != null) {
                                    manualUrl = parsed.url
                                    pinInput = parsed.pin
                                } else {
                                    manualUrl = raw
                                }
                            },
                            label = { Text("LAN / Tailscale IP or vidplayerlink:// link") },
                            placeholder = { Text("e.g. 192.168.1.25:48921 or 100.x.x.x") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedTextField(
                                value = pinInput,
                                onValueChange = { pinInput = it.filter { ch -> ch.isDigit() }.take(6) },
                                label = { Text("6-digit PIN") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            Button(
                                enabled = manualUrl.isNotBlank() && pinInput.length >= 4 && !isPairing,
                                shape = CircleShape,
                                onClick = {
                                    pairError = null
                                    isPairing = true
                                    onPair(manualUrl, pinInput) { result ->
                                        isPairing = false
                                        result.fold(
                                            onSuccess = { peer ->
                                                manualUrl = ""
                                                pinInput = ""
                                                selectedRemotePeer = peer
                                            },
                                            onFailure = { err ->
                                                pairError = err.message ?: "Could not pair with device"
                                            },
                                        )
                                    }
                                },
                            ) {
                                if (isPairing) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Rounded.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Pair")
                                }
                            }
                        }

                        pairError?.let { err ->
                            Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }

            // 3. Paired Devices
            item {
                Text(
                    text = "Paired devices (${pairedPeers.size})",
                    style = MaterialTheme.typography.titleMedium,
                )
            }

            if (pairedPeers.isEmpty()) {
                item {
                    Text(
                        text = "Turn on Host Mode in Vidplayer on your Mac and pair above to browse, stream, AI-search, and control it remotely.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                items(pairedPeers, key = { it.id }) { peer ->
                    Surface(
                        shape = RoundedCornerShape(18.dp),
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
                                    Text(peer.name, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "${peer.platform.uppercase()} · ${peer.baseUrl}",
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                IconButton(onClick = { onUnpairPeer(peer) }) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Unpair")
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = {
                                        onBrowsePeer(peer)
                                        onDismiss()
                                    },
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                ) {
                                    Text("Browse")
                                }
                                FilledTonalButton(
                                    onClick = { onSyncPeer(peer) },
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                ) {
                                    Text("Sync")
                                }
                                OutlinedButton(
                                    onClick = { selectedRemotePeer = peer },
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                ) {
                                    Text("Remote")
                                }
                            }
                        }
                    }
                }
            }

            // 4. Live Remote Control Deck
            selectedRemotePeer?.let { peer ->
                item {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "Remote · ${peer.name}",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    text = when {
                                        !remoteState.isActive -> "Idle"
                                        remoteState.isPlaying -> "Playing"
                                        else -> "Paused"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (remoteState.isPlaying) Color(0xFF81C784) else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }

                            if (remoteState.isActive) {
                                Text(
                                    text = remoteState.title ?: "Now playing",
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (remoteState.durationMs > 0L) {
                                    val progress = (remoteState.positionMs.toFloat() / remoteState.durationMs.toFloat()).coerceIn(0f, 1f)
                                    LinearProgressIndicator(
                                        progress = { progress },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(
                                            VideoFormats.formatDurationMs(remoteState.positionMs),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Text(
                                            VideoFormats.formatDurationMs(remoteState.durationMs),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }

                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceEvenly,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    IconButton(onClick = {
                                        scope.launch { onSendRemoteCommand(peer, "previous", null)?.let { remoteState = it } }
                                    }) {
                                        Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous")
                                    }
                                    IconButton(onClick = {
                                        scope.launch { onSendRemoteCommand(peer, "seek_by", -5_000.0)?.let { remoteState = it } }
                                    }) {
                                        Icon(Icons.Rounded.FastRewind, contentDescription = "Back 5s")
                                    }
                                    FilledIconButton(onClick = {
                                        scope.launch { onSendRemoteCommand(peer, "toggle", null)?.let { remoteState = it } }
                                    }) {
                                        Icon(
                                            if (remoteState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                            contentDescription = "Play/Pause",
                                        )
                                    }
                                    IconButton(onClick = {
                                        scope.launch { onSendRemoteCommand(peer, "seek_by", 5_000.0)?.let { remoteState = it } }
                                    }) {
                                        Icon(Icons.Rounded.FastForward, contentDescription = "Forward 5s")
                                    }
                                    IconButton(onClick = {
                                        scope.launch { onSendRemoteCommand(peer, "next", null)?.let { remoteState = it } }
                                    }) {
                                        Icon(Icons.Rounded.SkipNext, contentDescription = "Next")
                                    }
                                    IconButton(onClick = {
                                        scope.launch { onSendRemoteCommand(peer, "toggle_mute", null)?.let { remoteState = it } }
                                    }) {
                                        Icon(
                                            if (remoteState.muted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                                            contentDescription = "Mute",
                                        )
                                    }
                                }
                            } else {
                                Text(
                                    text = "Play a video on ${peer.name} (or tap LAN handoff in the player) to control playback live here.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun LinkAddressRow(
    label: String,
    url: String,
    onCopy: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                url,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onCopy) {
            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy $label", modifier = Modifier.size(18.dp))
        }
    }
}
