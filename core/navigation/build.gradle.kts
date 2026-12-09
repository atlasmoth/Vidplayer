plugins {
    alias(libs.plugins.vidplayer.android.library)
    alias(libs.plugins.vidplayer.android.compose)
}

android {
    namespace = "ebuka.vidplayer.core.navigation"
}

dependencies {
    api(libs.androidx.navigation3.runtime)
    api(libs.androidx.navigation3.ui)
    api(libs.kotlinx.serialization.json)
    implementation(libs.androidx.core.ktx)
}
