plugins {
    alias(libs.plugins.vidplayer.android.library)
}

android {
    namespace = "ebuka.vidplayer.core.player"
}

dependencies {
    api(projects.core.model)
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.okhttp)

    api(libs.androidx.media3.exoplayer)
    api(libs.androidx.media3.common)
    api(libs.androidx.media3.session)
    implementation(libs.androidx.media3.datasource.okhttp)

    implementation(platform(libs.koin.bom))
    implementation(libs.koin.android)
}
