package ebuka.vidplayer.core.player.di

import ebuka.vidplayer.core.player.AmbientGlowSampler
import ebuka.vidplayer.core.player.AudioEnhancerController
import ebuka.vidplayer.core.player.CastController
import ebuka.vidplayer.core.player.ChapterExtractor
import ebuka.vidplayer.core.player.DelayAudioProcessor
import ebuka.vidplayer.core.player.EqualizerController
import ebuka.vidplayer.core.player.FilmstripExtractor
import ebuka.vidplayer.core.player.FrameCaptureHelper
import ebuka.vidplayer.core.player.LivePlaybackNotificationManager
import ebuka.vidplayer.core.player.LocalCastHttpServer
import ebuka.vidplayer.core.player.MediaTechInspector
import ebuka.vidplayer.core.player.MiniPlayerCoordinator
import ebuka.vidplayer.core.player.NetworkCredentialStore
import ebuka.vidplayer.core.player.PipController
import ebuka.vidplayer.core.player.PreviewPlayerController
import ebuka.vidplayer.core.player.SeekPreviewExtractor
import ebuka.vidplayer.core.player.SubtitleSearchService
import ebuka.vidplayer.core.player.VideoClipExporter
import ebuka.vidplayer.core.player.VidplayerMediaFactory
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

val playerCoreModule = module {
    single { NetworkCredentialStore() }
    single { VidplayerMediaFactory(androidContext(), get(), get()) }
    single { PreviewPlayerController(get()) }
    single { LivePlaybackNotificationManager(androidContext()) }
    single { SeekPreviewExtractor(androidContext()) }
    single { FilmstripExtractor(androidContext()) }
    single { MiniPlayerCoordinator() }
    single { PipController(androidContext()) }
    single { AmbientGlowSampler(androidContext()) }
    single { FrameCaptureHelper(androidContext()) }
    single { ChapterExtractor(androidContext()) }
    single { MediaTechInspector(androidContext()) }
    single { SubtitleSearchService(androidContext(), get(), get()) }
    single { VideoClipExporter(androidContext()) }
    single { LocalCastHttpServer(androidContext()) }
    single { CastController(androidContext(), get()) }
    factory { AudioEnhancerController() }
    factory { EqualizerController() }
    factory { DelayAudioProcessor() }
}
