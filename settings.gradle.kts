pluginManagement {
    includeBuild("build-logic")
    repositories {
        google {
            content {
                includeGroupByRegex("androidx.*")
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google {
            content {
                includeGroupByRegex("androidx.*")
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
            }
        }
        mavenCentral()
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

rootProject.name = "Vidplayer"

include(":app")
include(":core:model")
include(":core:designsystem")
include(":core:navigation")
include(":core:data")
include(":core:player")
include(":core:search")
include(":feature:library:api")
include(":feature:library:impl")
include(":feature:player:api")
include(":feature:player:impl")
include(":feature:sources:api")
include(":feature:sources:impl")
include(":thirdparty:sherpa-onnx")
