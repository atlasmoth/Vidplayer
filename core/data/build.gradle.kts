plugins {
    alias(libs.plugins.vidplayer.android.library)
    alias(libs.plugins.ksp)
}

android {
    namespace = "ebuka.vidplayer.core.data"

    defaultConfig {
        javaCompileOptions {
            annotationProcessorOptions {
                arguments["objectbox.modelPath"] = "$projectDir/objectbox-models/default.json"
            }
        }
    }
}

dependencies {
    api(projects.core.model)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.documentfile)
    implementation(libs.androidx.biometric)
    implementation(libs.smbj)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.guava)
    implementation(libs.kotlinx.serialization.json)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    api(libs.objectbox.android)
    api(libs.objectbox.kotlin)
    annotationProcessor(libs.objectbox.processor)

    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.work.runtime.ktx)

    implementation(platform(libs.ktor.bom))
    implementation(libs.ktor.client.core)
    implementation(libs.ktor.client.okhttp)
    implementation(libs.ktor.client.content.negotiation)
    implementation(libs.ktor.serialization.kotlinx.json)
    implementation(libs.okhttp)

    implementation(libs.androidx.media3.common)
    implementation(libs.androidx.media3.inspector)
    implementation(libs.androidx.media3.inspector.frame)

    implementation(platform(libs.koin.bom))
    implementation(libs.koin.android)
    implementation(libs.koin.androidx.workmanager)
}
