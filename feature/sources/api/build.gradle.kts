plugins {
    alias(libs.plugins.vidplayer.android.library)
}

android {
    namespace = "ebuka.vidplayer.feature.sources.api"
}

dependencies {
    api(projects.core.navigation)
}
