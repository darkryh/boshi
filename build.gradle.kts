plugins {
    // Declare plugins to make them available to subprojects
    // Client multiplatform compose plugins
    alias(libs.plugins.kotlinJvm) apply false
    alias(libs.plugins.kotlinSerialization) apply false
}

// Shared configuration for all projects
allprojects {
    group = "com.ead.boshi"
    version = "1.0.0"

    // Declare plugin versions for server modules that use kotlin("jvm") notation
    pluginManager.withPlugin("org.jetbrains.kotlin.jvm") {
        // JVM plugin is applied - nothing extra needed
    }
}

subprojects {
    // The published Katalyst BOM is the sole authority for every Katalyst module version.
    // Test configurations inherit these constraints from implementation.
    pluginManager.withPlugin("org.jetbrains.kotlin.jvm") {
        dependencies {
            add("implementation", platform(libs.katalyst.bom))
        }
    }

    tasks.withType<Test>().configureEach {
        useJUnitPlatform()
        testLogging {
            events("failed", "skipped")
            exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
            showStandardStreams = true
        }
    }
}
