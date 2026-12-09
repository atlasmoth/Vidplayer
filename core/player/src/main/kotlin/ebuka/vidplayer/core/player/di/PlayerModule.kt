package ebuka.vidplayer.core.player.di

import ebuka.vidplayer.core.player.LivePlaybackNotificationManager
import ebuka.vidplayer.core.player.PreviewPlayerController
import ebuka.vidplayer.core.player.VidplayerMediaFactory
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

val playerCoreModule = module {
    single { VidplayerMediaFactory(androidContext(), get()) }
    single { PreviewPlayerController(get()) }
    single { LivePlaybackNotificationManager(androidContext()) }
}
