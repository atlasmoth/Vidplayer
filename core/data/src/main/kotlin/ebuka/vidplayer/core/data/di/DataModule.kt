package ebuka.vidplayer.core.data.di

import androidx.room.Room
import ebuka.vidplayer.core.data.backup.BackupManager
import ebuka.vidplayer.core.data.fs.FilesystemVideoScanner
import ebuka.vidplayer.core.data.local.db.VidplayerDatabase
import ebuka.vidplayer.core.data.local.prefs.PreferencesRepository
import ebuka.vidplayer.core.data.network.SmbWebDavScanner
import ebuka.vidplayer.core.data.network.VidsApiClient
import ebuka.vidplayer.core.data.network.VidplayerLinkBridge
import ebuka.vidplayer.core.data.network.VidplayerLinkClient
import ebuka.vidplayer.core.data.network.VidplayerLinkHostServer
import ebuka.vidplayer.core.data.network.WifiTransferServer
import ebuka.vidplayer.core.data.repository.LibraryRepository
import ebuka.vidplayer.core.data.saf.SafVideoScanner
import ebuka.vidplayer.core.data.security.BiometricVaultManager
import ebuka.vidplayer.core.data.storage.StorageAnalyzer
import ebuka.vidplayer.core.data.thumbnails.ThumbnailGenerator
import ebuka.vidplayer.core.data.work.FolderSyncWorker
import ebuka.vidplayer.core.data.work.ThumbnailPreloadWorker
import ebuka.vidplayer.core.data.work.WorkScheduler
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import org.koin.android.ext.koin.androidContext
import org.koin.androidx.workmanager.dsl.workerOf
import org.koin.dsl.module
import java.util.concurrent.TimeUnit

val dataModule = module {
    single {
        Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
            isLenient = true
        }
    }

    single {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    single {
        HttpClient(OkHttp) {
            engine {
                preconfigured = get<OkHttpClient>()
            }
            install(ContentNegotiation) {
                json(get())
            }
            install(HttpTimeout) {
                connectTimeoutMillis = 10_000
                requestTimeoutMillis = 25_000
            }
        }
    }

    single {
        Room.databaseBuilder(
            androidContext(),
            VidplayerDatabase::class.java,
            "vidplayer.db",
        )
            .fallbackToDestructiveMigration(dropAllTables = true)
            .build()
    }

    single { get<VidplayerDatabase>().mediaSourceDao() }
    single { get<VidplayerDatabase>().videoDao() }
    single { get<VidplayerDatabase>().playbackProgressDao() }
    single { get<VidplayerDatabase>().playlistDao() }
    single { get<VidplayerDatabase>().bookmarkDao() }
    single { get<VidplayerDatabase>().folderProfileDao() }

    single { PreferencesRepository(androidContext()) }
    single { SafVideoScanner(androidContext()) }
    single { FilesystemVideoScanner(androidContext()) }
    single { VidsApiClient(get()) }
    single { VidplayerLinkBridge() }
    single { VidplayerLinkClient(androidContext(), get(), get()) }
    single { VidplayerLinkHostServer(androidContext(), get(), get(), get(), get(), get(), get()) }
    single { SmbWebDavScanner(get()) }
    single { WifiTransferServer(androidContext(), get()) }
    single { BiometricVaultManager() }
    single { StorageAnalyzer(get()) }
    single { BackupManager(androidContext(), get(), get(), get(), get(), get(), get()) }
    single { ThumbnailGenerator(androidContext()) }
    single { WorkScheduler(androidContext()) }

    single {
        LibraryRepository(
            context = androidContext(),
            sourceDao = get(),
            videoDao = get(),
            progressDao = get(),
            playlistDao = get(),
            bookmarkDao = get(),
            folderProfileDao = get(),
            safScanner = get(),
            filesystemScanner = get(),
            vidsApiClient = get(),
            vidplayerLinkClient = get(),
            smbWebDavScanner = get(),
            thumbnailGenerator = get(),
            workScheduler = get(),
            preferencesRepository = get(),
            json = get(),
        )
    }

    workerOf(::FolderSyncWorker)
    workerOf(::ThumbnailPreloadWorker)
}
