package ebuka.vidplayer.feature.player.impl.di

import android.content.Intent
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.deeplink.ActionExtrasKey
import androidx.navigation3.runtime.deeplink.BackStackMatcher
import androidx.navigation3.runtime.deeplink.DeepLinkMatcher
import androidx.navigation3.runtime.deeplink.DeepLinkRequest
import androidx.navigation3.runtime.deeplink.DeepLinkUri
import androidx.navigation3.runtime.deeplink.UriDeepLinkMatcher
import androidx.navigation3.runtime.deeplink.withBackStack
import ebuka.vidplayer.core.navigation.Navigator
import ebuka.vidplayer.core.navigation.VidplayerDeepLinks
import ebuka.vidplayer.feature.library.api.LibraryKey
import ebuka.vidplayer.feature.player.api.PlayerKey
import ebuka.vidplayer.feature.player.impl.PlayerScreen
import ebuka.vidplayer.feature.player.impl.PlayerViewModel
import org.koin.android.ext.koin.androidContext
import org.koin.androidx.scope.dsl.activityRetainedScope
import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.core.module.dsl.viewModel
import org.koin.core.qualifier.named
import org.koin.dsl.module
import org.koin.dsl.navigation3.navigation

private class ExternalVideoDeepLinkMatcher :
    DeepLinkMatcher<PlayerKey, DeepLinkMatcher.MatchResult<PlayerKey>>() {

    override fun matchRequest(request: DeepLinkRequest): MatchResult<PlayerKey>? {
        val action = request.extras[DeepLinkRequest.ActionExtrasKey]
        val uri = request.uri?.toString() ?: return null
        if (action != Intent.ACTION_VIEW) return null

        val mimeType = request.extras[DeepLinkRequest.Companion.MimeTypeExtrasKey]
        val isVideoMime = mimeType?.startsWith("video/") == true
        val isExternalScheme = uri.startsWith("content://") || uri.startsWith("file://")
        if (!isVideoMime && !isExternalScheme) return null

        return MatchResult(PlayerKey(externalUri = uri))
    }
}

@OptIn(KoinExperimentalAPI::class)
val playerFeatureModule = module {
    viewModel {
        PlayerViewModel(
            context = androidContext(),
            libraryRepository = get(),
            preferencesRepository = get(),
            mediaFactory = get(),
            previewController = get(),
            liveNotificationManager = get(),
            seekPreviewExtractor = get(),
            filmstripExtractor = get(),
            miniPlayerCoordinator = get(),
            pipController = get(),
            frameCaptureHelper = get(),
            chapterExtractor = get(),
            audioEnhancer = get(),
            equalizerController = get(),
            delayAudioProcessor = get(),
            ambientGlowSampler = get(),
            subtitleSearchService = get(),
            clipExporter = get(),
            castController = get(),
            playbackYieldSignal = get(),
            visualIndexCoordinator = get(),
            speechModelManager = get(),
            offlineSubtitleGenerator = get(),
            aiDubController = get(),
            vidplayerLinkBridge = get(),
            vidplayerLinkClient = get(),
            vidplayerLinkHostServer = get(),
        )
    }

    activityRetainedScope {
        navigation<PlayerKey> { key ->
            val navigator = get<Navigator>()
            PlayerScreen(
                key = key,
                onBack = { navigator.goBack() },
            )
        }
    }

    single<BackStackMatcher<*, NavKey>>(named("player_video_deeplink")) {
        UriDeepLinkMatcher(
            uriPattern = DeepLinkUri(VidplayerDeepLinks.VIDEO_URI),
            serializer = PlayerKey.serializer(),
        ).withBackStack { matchResult ->
            listOf(LibraryKey(), matchResult.key)
        }
    }

    single<BackStackMatcher<*, NavKey>>(named("player_external_video_deeplink")) {
        ExternalVideoDeepLinkMatcher().withBackStack { matchResult ->
            listOf(LibraryKey(), matchResult.key)
        }
    }
}
