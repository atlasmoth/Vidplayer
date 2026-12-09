plugins {
    alias(libs.plugins.vidplayer.android.library)
}

android {
    namespace = "ebuka.vidplayer.feature.library.api"
}

dependencies {
    api(projects.core.navigation)
}
