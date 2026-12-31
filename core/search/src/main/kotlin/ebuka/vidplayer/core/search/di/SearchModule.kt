package ebuka.vidplayer.core.search.di

import ebuka.vidplayer.core.search.DuplicateFinderEngine
import ebuka.vidplayer.core.search.KeyframeSampler
import ebuka.vidplayer.core.search.LiteRtEmbeddingClient
import ebuka.vidplayer.core.search.ObjectBoxStoreProvider
import ebuka.vidplayer.core.search.PlaybackYieldSignal
import ebuka.vidplayer.core.search.VectorIndexStore
import ebuka.vidplayer.core.search.VisualIndexCoordinator
import ebuka.vidplayer.core.search.VisualModelManager
import ebuka.vidplayer.core.search.speech.AiDubController
import ebuka.vidplayer.core.search.speech.OfflineSubtitleGenerator
import ebuka.vidplayer.core.search.speech.SpeechModelManager
import ebuka.vidplayer.core.search.work.SpeechPackDownloadWorker
import ebuka.vidplayer.core.search.work.VisualIndexWorker
import ebuka.vidplayer.core.search.work.VisualModelDownloadWorker
import org.koin.android.ext.koin.androidContext
import org.koin.androidx.workmanager.dsl.workerOf
import org.koin.dsl.module

val searchModule = module {
    single { PlaybackYieldSignal() }
    single { ObjectBoxStoreProvider(androidContext()) }
    single { VisualModelManager(androidContext(), get()) }
    single { LiteRtEmbeddingClient(get(), get()) }
    single { VectorIndexStore(androidContext(), get()) }
    single { DuplicateFinderEngine(androidContext(), get()) }
    single { KeyframeSampler(androidContext()) }
    single {
        VisualIndexCoordinator(
            context = androidContext(),
            videoDao = get(),
            libraryRepository = get(),
            preferencesRepository = get(),
            modelManager = get(),
            embeddingClient = get(),
            keyframeSampler = get(),
            vectorIndexStore = get(),
        )
    }

    single { SpeechModelManager(androidContext(), get()) }
    single { OfflineSubtitleGenerator(androidContext(), get(), get(), get(), get()) }
    single { AiDubController(get()) }

    workerOf(::VisualModelDownloadWorker)
    workerOf(::VisualIndexWorker)
    workerOf(::SpeechPackDownloadWorker)
}
