package ebuka.vidplayer.core.navigation

object VidplayerDeepLinks {
    const val SCHEME = "vidplayer"
    const val LIBRARY_URI = "$SCHEME://library"
    const val FOLDER_URI = "$SCHEME://folder/{folderId}"
    const val VIDEO_URI = "$SCHEME://video/{videoId}"
    const val SOURCES_URI = "$SCHEME://sources"
}
