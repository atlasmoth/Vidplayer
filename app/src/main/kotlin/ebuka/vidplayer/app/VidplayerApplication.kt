package ebuka.vidplayer.app

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.annotation.ExperimentalCoilApi
import coil3.network.ktor3.KtorNetworkFetcherFactory
import ebuka.vidplayer.app.di.appModule
import ebuka.vidplayer.core.data.di.dataModule
import ebuka.vidplayer.core.data.repository.LibraryRepository
import ebuka.vidplayer.core.data.work.WorkScheduler
import ebuka.vidplayer.core.player.NetworkCredentialStore
import ebuka.vidplayer.core.player.di.playerCoreModule
import ebuka.vidplayer.core.search.di.searchModule
import ebuka.vidplayer.feature.library.impl.di.libraryFeatureModule
import ebuka.vidplayer.feature.player.impl.di.playerFeatureModule
import ebuka.vidplayer.feature.sources.impl.di.sourcesFeatureModule
import io.ktor.client.HttpClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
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
                searchModule,
                libraryFeatureModule,
                playerFeatureModule,
                sourcesFeatureModule,
                appModule,
            )
        }
        get<WorkScheduler>().schedulePeriodicSync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            val repo = get<LibraryRepository>()
            val store = get<NetworkCredentialStore>()
            repo.getAllNetworkCredentials().forEach { (host, creds) ->
                store.put(host, creds)
            }
        }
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
