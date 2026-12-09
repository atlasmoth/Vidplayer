package ebuka.vidplayer.app

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.annotation.ExperimentalCoilApi
import coil3.network.ktor3.KtorNetworkFetcherFactory
import ebuka.vidplayer.app.di.appModule
import ebuka.vidplayer.core.data.di.dataModule
import ebuka.vidplayer.core.data.work.WorkScheduler
import ebuka.vidplayer.core.player.di.playerCoreModule
import ebuka.vidplayer.feature.library.impl.di.libraryFeatureModule
import ebuka.vidplayer.feature.player.impl.di.playerFeatureModule
import ebuka.vidplayer.feature.sources.impl.di.sourcesFeatureModule
import io.ktor.client.HttpClient
import org.koin.android.ext.android.get
import org.koin.android.ext.koin.androidContext
import org.koin.androidx.workmanager.koin.workManagerFactory
import org.koin.core.context.startKoin

class VidplayerApplication : Application(), SingletonImageLoader.Factory {

    override fun onCreate() {
        super.onCreate()
        startKoin {
            androidContext(this@VidplayerApplication)
            workManagerFactory()
            modules(
                dataModule,
                playerCoreModule,
                libraryFeatureModule,
                playerFeatureModule,
                sourcesFeatureModule,
                appModule,
            )
        }
        get<WorkScheduler>().schedulePeriodicSync()
    }

    @OptIn(ExperimentalCoilApi::class)
    override fun newImageLoader(context: PlatformContext): ImageLoader {
        val httpClient = get<HttpClient>()
        return ImageLoader.Builder(context)
            .components {
                add(KtorNetworkFetcherFactory(httpClient))
            }
            .build()
    }
}
