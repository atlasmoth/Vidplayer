package ebuka.vidplayer.app.di

import ebuka.vidplayer.core.navigation.Navigator
import ebuka.vidplayer.feature.library.api.LibraryKey
import org.koin.androidx.scope.dsl.activityRetainedScope
import org.koin.dsl.module

val appModule = module {
    activityRetainedScope {
        scoped {
            Navigator(
                startDestination = LibraryKey(),
                deepLinkMatchers = getAll(),
            )
        }
    }
}
