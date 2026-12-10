plugins {
    alias(libs.plugins.vidplayer.android.feature)
}

android {
    namespace = "ebuka.vidplayer.feature.library.impl"
}

dependencies {
    implementation(projects.feature.library.api)
    implementation(projects.feature.player.api)
    implementation(projects.feature.sources.api)
    implementation(projects.core.designsystem)
    implementation(projects.core.data)
    implementation(projects.core.player)
    implementation(projects.core.search)
    implementation(projects.core.navigation)

    implementation(libs.androidx.biometric)
    implementation(libs.androidx.media3.ui.compose)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.ktor3)
}
