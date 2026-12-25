package ebuka.vidplayer.app

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.annotation.ExperimentalCoilApi
import coil3.network.ktor3.KtorNetworkFetcherFactory
import android.graphics.BitmapFactory
import ebuka.vidplayer.app.di.appModule
import ebuka.vidplayer.core.data.di.dataModule
import ebuka.vidplayer.core.data.network.VidplayerLinkBridge
import ebuka.vidplayer.core.data.network.VidplayerLinkHostServer
import ebuka.vidplayer.core.data.repository.LibraryRepository
import ebuka.vidplayer.core.data.work.WorkScheduler
import ebuka.vidplayer.core.model.LinkSearchHitDto
import ebuka.vidplayer.core.player.NetworkCredentialStore
import ebuka.vidplayer.core.player.di.playerCoreModule
import ebuka.vidplayer.core.search.VisualIndexCoordinator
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
        wireVidplayerLinkHost()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            val repo = get<LibraryRepository>()
            val store = get<NetworkCredentialStore>()
            repo.getAllNetworkCredentials().forEach { (host, creds) ->
                store.put(host, creds)
            }
        }
    }

    private fun wireVidplayerLinkHost() {
        val bridge = get<VidplayerLinkBridge>()
        val hostServer = get<VidplayerLinkHostServer>()
        val coordinator = get<VisualIndexCoordinator>()
        val repo = get<LibraryRepository>()

        bridge.registerHostServiceLauncher { shouldRun ->
            if (shouldRun) {
                VidplayerLinkHostService.start(this)
            } else {
                VidplayerLinkHostService.stop(this)
            }
        }

        hostServer.setSearchDelegate(
            object : VidplayerLinkHostServer.SearchDelegate {
                override suspend fun getAiStats(): Pair<Boolean, Int> {
                    val ready = coordinator.modelManager.isModelReady()
                    val prog = coordinator.indexProgress.value
                    return (ready && prog.totalEmbeddings > 0) to prog.indexedVideos
                }

                override suspend fun searchText(
                    query: String,
                    limit: Int,
                    excludedSourceIds: Set<String>,
                ): List<LinkSearchHitDto> {
                    val hits = coordinator.searchByText(
                        query = query,
                        activeSourceId = null,
                        lockedSourceIds = excludedSourceIds,
                    )
                    return hits.take(limit).map { h ->
                        LinkSearchHitDto(
                            videoId = h.videoId,
                            score = h.score,
                            matchedTimestampMs = h.matchedTimestampMs,
                            kind = if (h.isVisualMatch) "visual" else "title",
                        )
                    }
                }

                override suspend fun searchImage(
                    jpegBytes: ByteArray,
                    excludedSourceIds: Set<String>,
                ): List<LinkSearchHitDto> {
                    val bmp = BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size) ?: return emptyList()
                    return try {
                        val hits = coordinator.searchByBitmap(
                            bitmap = bmp,
                            activeSourceId = null,
                            lockedSourceIds = excludedSourceIds,
                        )
                        hits.map { h ->
                            LinkSearchHitDto(
                                videoId = h.videoId,
                                score = h.score,
                                matchedTimestampMs = h.matchedTimestampMs,
                                kind = "visual",
                            )
                        }
                    } finally {
                        if (!bmp.isRecycled) bmp.recycle()
                    }
                }

                override suspend fun searchSimilar(
                    videoId: String,
                    excludedSourceIds: Set<String>,
                ): List<LinkSearchHitDto> {
                    val vid = repo.getVideoById(videoId) ?: return emptyList()
                    val hits = coordinator.searchSimilarToVideo(
                        videoId = vid.id,
                        fallbackThumbnailPath = vid.thumbnailPath,
                        activeSourceId = null,
                        lockedSourceIds = excludedSourceIds,
                    )
                    return hits.map { h ->
                        LinkSearchHitDto(
                            videoId = h.videoId,
                            score = h.score,
                            matchedTimestampMs = h.matchedTimestampMs,
                            kind = "visual",
                        )
                    }
                }

                override suspend fun searchInVideo(videoId: String, query: String): List<LinkSearchHitDto> {
                    val hits = coordinator.searchByText(
                        query = query,
                        activeSourceId = null,
                        lockedSourceIds = emptySet(),
                    ).filter { it.videoId == videoId }
                    return hits.map { h ->
                        LinkSearchHitDto(
                            videoId = h.videoId,
                            score = h.score,
                            matchedTimestampMs = h.matchedTimestampMs,
                            kind = if (h.isVisualMatch) "visual" else "title",
                        )
                    }
                }
            },
        )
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
