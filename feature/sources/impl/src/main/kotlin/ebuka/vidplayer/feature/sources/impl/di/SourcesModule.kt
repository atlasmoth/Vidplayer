package ebuka.vidplayer.feature.sources.impl.di

import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.deeplink.BackStackMatcher
import androidx.navigation3.runtime.deeplink.DeepLinkUri
import androidx.navigation3.runtime.deeplink.UriDeepLinkMatcher
import androidx.navigation3.runtime.deeplink.withBackStack
import ebuka.vidplayer.core.navigation.Navigator
import ebuka.vidplayer.core.navigation.VidplayerDeepLinks
import ebuka.vidplayer.feature.library.api.LibraryKey
import ebuka.vidplayer.feature.sources.api.SourcesKey
import ebuka.vidplayer.feature.sources.impl.SourcesScreen
import ebuka.vidplayer.feature.sources.impl.SourcesViewModel
import org.koin.androidx.scope.dsl.activityRetainedScope
import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.core.module.dsl.viewModelOf
import org.koin.core.qualifier.named
import org.koin.dsl.module
import org.koin.dsl.navigation3.navigation

@OptIn(KoinExperimentalAPI::class)
val sourcesFeatureModule = module {
    viewModelOf(::SourcesViewModel)

    activityRetainedScope {
        navigation<SourcesKey> {
            val navigator = get<Navigator>()
            SourcesScreen(
                onBack = { navigator.goBack() },
                onOpenLibrary = { folderId ->
                    navigator.popToRoot(LibraryKey(folderId = folderId))
                },
            )
        }
    }

    single<BackStackMatcher<*, NavKey>>(named<SourcesKey>()) {
        UriDeepLinkMatcher(
            uriPattern = DeepLinkUri(VidplayerDeepLinks.SOURCES_URI),
            serializer = SourcesKey.serializer(),
        ).withBackStack { matchResult ->
            listOf(LibraryKey(), matchResult.key)
        }
    }
}
