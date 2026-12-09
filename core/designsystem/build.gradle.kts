plugins {
    alias(libs.plugins.vidplayer.android.library)
    alias(libs.plugins.vidplayer.android.compose)
}

android {
    namespace = "ebuka.vidplayer.core.designsystem"
}

dependencies {
    implementation(libs.androidx.core.ktx)
    api(libs.androidx.compose.material3)
    api(libs.androidx.compose.material3.adaptive)
    api(libs.androidx.compose.material.icons.extended)
}
