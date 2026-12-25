package ebuka.vidplayer.feature.library.impl.di

import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.deeplink.BackStackMatcher
import androidx.navigation3.runtime.deeplink.DeepLinkUri
import androidx.navigation3.runtime.deeplink.UriDeepLinkMatcher
import androidx.navigation3.runtime.deeplink.withBackStack
import ebuka.vidplayer.core.navigation.Navigator
import ebuka.vidplayer.core.navigation.VidplayerDeepLinks
import ebuka.vidplayer.feature.library.api.LibraryKey
import ebuka.vidplayer.feature.library.impl.LibraryScreen
import ebuka.vidplayer.feature.library.impl.LibraryViewModel
import ebuka.vidplayer.feature.player.api.PlayerKey
import ebuka.vidplayer.feature.sources.api.SourcesKey
import org.koin.androidx.scope.dsl.activityRetainedScope
import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.core.module.dsl.viewModelOf
import org.koin.core.qualifier.named
import org.koin.dsl.module
import org.koin.dsl.navigation3.navigation

@OptIn(KoinExperimentalAPI::class)
val libraryFeatureModule = module {
    viewModelOf(::LibraryViewModel)

    activityRetainedScope {
        navigation<LibraryKey> { key ->
            val navigator = get<Navigator>()
            LibraryScreen(
                initialFolderId = key.folderId,
                onOpenVideo = { video, startPositionMs, transitionOrigin ->
                    navigator.goTo(
                        PlayerKey(
                            videoId = video.id,
                            sourceId = video.sourceId,
                            startPositionMs = startPositionMs,
                            transitionOrigin = transitionOrigin,
                            previewThumbnailPath = video.thumbnailPath,
                        ),
                    )
                },
                onOpenSources = {
                    navigator.goTo(SourcesKey)
                },
            )
        }
    }

    single<BackStackMatcher<*, NavKey>>(named("library_root_deeplink")) {
        UriDeepLinkMatcher(
            uriPattern = DeepLinkUri(VidplayerDeepLinks.LIBRARY_URI),
            serializer = LibraryKey.serializer(),
        ).withBackStack { matchResult ->
            listOf(matchResult.key)
        }
    }

    single<BackStackMatcher<*, NavKey>>(named("library_folder_deeplink")) {
        UriDeepLinkMatcher(
            uriPattern = DeepLinkUri(VidplayerDeepLinks.FOLDER_URI),
            serializer = LibraryKey.serializer(),
        ).withBackStack { matchResult ->
            listOf(matchResult.key)
        }
    }
}
