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
    // Composite include of the local katalyst checkout. Contributes BOTH dependency substitutions
    // (every katalyst-* artifact builds from source) AND the `io.github.darkryh.katalyst` plugin.
    // Required for katalyst-tui (the embedded terminal inspector), which is a runnable app and is
    // deliberately not published to Maven Central. Without the checkout the build still works from
    // Central 1.0.0-alpha02 — it just runs with plain logs instead of the TUI.
    val katalystCheckout = file("../../../Libraries/Backend/katalyst")
    if (katalystCheckout.exists()) {
        includeBuild(katalystCheckout)
    }
    repositories {
        // katalyst-tui pulls io.github.darkryh:dispatch-* from the local Maven repo, and dispatch's
        // Compose runtime needs androidx artifacts from google(). The consuming build resolves a
        // substituted project's externals, so these repos are needed here.
        mavenLocal()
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
