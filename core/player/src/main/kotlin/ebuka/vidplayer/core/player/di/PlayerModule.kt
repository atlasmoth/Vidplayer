package ebuka.vidplayer.core.player.di

import ebuka.vidplayer.core.player.AudioEnhancerController
import ebuka.vidplayer.core.player.CastController
import ebuka.vidplayer.core.player.ChapterExtractor
import ebuka.vidplayer.core.player.DelayAudioProcessor
import ebuka.vidplayer.core.player.FrameCaptureHelper
import ebuka.vidplayer.core.player.LivePlaybackNotificationManager
import ebuka.vidplayer.core.player.LocalCastHttpServer
import ebuka.vidplayer.core.player.PreviewPlayerController
import ebuka.vidplayer.core.player.SeekPreviewExtractor
import ebuka.vidplayer.core.player.VideoClipExporter
import ebuka.vidplayer.core.player.VidplayerMediaFactory
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

val playerCoreModule = module {
    single { VidplayerMediaFactory(androidContext(), get()) }
    single { PreviewPlayerController(get()) }
    single { LivePlaybackNotificationManager(androidContext()) }
    single { SeekPreviewExtractor(androidContext()) }
    single { FrameCaptureHelper(androidContext()) }
    single { ChapterExtractor(androidContext()) }
    single { VideoClipExporter(androidContext()) }
    single { LocalCastHttpServer(androidContext()) }
    single { CastController(androidContext(), get()) }
    factory { AudioEnhancerController() }
    factory { DelayAudioProcessor() }
}
