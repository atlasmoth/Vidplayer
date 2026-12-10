plugins {
    alias(libs.plugins.vidplayer.android.feature)
}

android {
    namespace = "ebuka.vidplayer.feature.sources.impl"
}

dependencies {
    implementation(projects.feature.sources.api)
    implementation(projects.feature.library.api)
    implementation(projects.core.designsystem)
    implementation(projects.core.data)
    implementation(projects.core.player)
    implementation(projects.core.search)
    implementation(projects.core.navigation)
    implementation(libs.androidx.biometric)
}
