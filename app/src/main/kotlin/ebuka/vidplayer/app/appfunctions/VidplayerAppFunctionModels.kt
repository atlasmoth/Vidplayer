package ebuka.vidplayer.app.appfunctions

import androidx.appfunctions.AppFunctionSerializable

/**
 * A single video match returned by Vidplayer's on-device AI visual search
 * or title/metadata search. Locked Vault videos are never included.
 */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class VideoSearchMatch(
    /** Unique Vidplayer video identifier that can be passed to playVideo or handoffVideoToPairedDevice. */
    val videoId: String,
    /** Human-readable video title. */
    val title: String,
    /** Total duration of the video in milliseconds. */
    val durationMs: Long,
    /** Best matching scene timestamp in milliseconds (0 if matched by title/metadata rather than a specific visual scene). */
    val matchedTimestampMs: Long,
    /** Match source: "visual" for on-device EmbeddingGemma 2 scene match or "title" for keyword match. */
    val matchKind: String,
    /** Relative relevance score between 0.0 and 1.0. */
    val score: Float,
    /** Parent folder name if available. */
    val folderName: String,
    /** Whether the user has favorited this video. */
    val isFavorite: Boolean,
)

/**
 * Result payload returned by Vidplayer's hybrid video search.
 */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class VideoSearchResponse(
    /** The normalized query that was searched. */
    val query: String,
    /** True when the on-device EmbeddingGemma 2 visual index is ready and was queried. */
    val aiVisualSearchReady: Boolean,
    /** Number of videos currently indexed for on-device visual scene search. */
    val totalIndexedVideos: Int,
    /** Ranked matching videos ordered by relevance, excluding any locked Vault sources. */
    val matches: List<VideoSearchMatch>,
)

/**
 * A recently watched video entry with playback resume progress.
 */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class WatchHistoryEntry(
    /** Unique Vidplayer video identifier. */
    val videoId: String,
    /** Human-readable video title. */
    val title: String,
    /** Last watched playback position in milliseconds. */
    val positionMs: Long,
    /** Total video duration in milliseconds. */
    val durationMs: Long,
    /** Playback completion percentage from 0 to 100. */
    val progressPercent: Int,
    /** True when the video is actively in progress and eligible to resume. */
    val inProgress: Boolean,
)

/**
 * List of recently watched non-locked videos in Vidplayer.
 */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class WatchHistoryResponse(
    /** Recently watched entries ordered from most recent to oldest. */
    val entries: List<WatchHistoryEntry>,
)

/**
 * Outcome of launching a video inside Vidplayer.
 */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class PlaybackLaunchResult(
    /** True when Vidplayer launched playback successfully. */
    val launched: Boolean,
    /** Video identifier being played. */
    val videoId: String,
    /** Video title being played. */
    val title: String,
    /** Starting playback timestamp in milliseconds. */
    val startPositionMs: Long,
    /** Human-readable status summary for the calling assistant. */
    val message: String,
)

/**
 * Outcome of handing off a video to a paired Mac or Android device over Vidplayer Link.
 */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class LinkHandoffResult(
    /** True when the paired device accepted the playback handoff request. */
    val sent: Boolean,
    /** Display name of the paired device that received the handoff. */
    val targetDeviceName: String,
    /** Video identifier handed off. */
    val videoId: String,
    /** Video title handed off. */
    val title: String,
    /** Timestamp in milliseconds sent to the remote device. */
    val positionMs: Long,
    /** Human-readable status summary. */
    val message: String,
)

/**
 * Current status of Vidplayer Link host mode on this Android device.
 */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class LinkHostStatus(
    /** True when the Vidplayer Link HTTP range-streaming server is active. */
    val isRunning: Boolean,
    /** Local device name advertised over NSD / Bonjour. */
    val deviceName: String,
    /** LAN Wi-Fi URL when hosting is active, or empty string if unavailable. */
    val lanUrl: String,
    /** Tailscale URL when connected to a tailnet and hosting is active, or empty string. */
    val tailscaleUrl: String,
    /** Number of paired remote Mac or Android devices currently configured. */
    val pairedDeviceCount: Int,
)

/**
 * Summary of exact and perceptually similar duplicate videos in non-locked libraries.
 */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class DuplicateSummaryResponse(
    /** Number of duplicate clusters detected. */
    val groupCount: Int,
    /** Total number of redundant duplicate files that could be removed while keeping one copy per cluster. */
    val duplicateFileCount: Int,
    /** Estimated storage bytes reclaimable by removing redundant duplicates. */
    val reclaimableBytes: Long,
    /** Human-readable summary of the duplicate scan. */
    val message: String,
)
