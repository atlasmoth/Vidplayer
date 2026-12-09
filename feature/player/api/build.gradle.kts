plugins {
    alias(libs.plugins.vidplayer.android.library)
}

android {
    namespace = "ebuka.vidplayer.feature.player.api"
}

dependencies {
    api(projects.core.navigation)
}
