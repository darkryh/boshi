rootProject.name = "boshi"

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

pluginManagement {
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

include(":boshi-server:boshi-app")
include(":boshi-server:boshi-auth")
include(":boshi-server:boshi-domain")
include(":boshi-server:boshi-application")
include(":boshi-server:boshi-api")
include(":boshi-server:boshi-storage")
include(":boshi-server:boshi-mail-renderer")
include(":boshi-server:boshi-smtp-transport")
include(":boshi-server:boshi-smtp-server")
include(":boshi-server:boshi-dns")
include(":boshi-server:boshi-scheduler")
include(":boshi-server:boshi-observability")
include(":boshi-server:boshi-demo")
