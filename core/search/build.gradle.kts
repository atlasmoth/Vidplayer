plugins {
    alias(libs.plugins.vidplayer.android.library)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "ebuka.vidplayer.core.search"
}

dependencies {
    api(projects.core.model)
    implementation(projects.core.data)

    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.okhttp)
    implementation(libs.google.litertlm)
    implementation(libs.commons.compress)
    implementation(projects.thirdparty.sherpaOnnx)

    implementation(platform(libs.koin.bom))
    implementation(libs.koin.android)
    implementation(libs.koin.androidx.workmanager)
    testImplementation(libs.junit)
}
