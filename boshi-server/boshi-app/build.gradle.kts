plugins {
    // The single Katalyst consumer plugin applies Kotlin JVM, kotlinx.serialization, the
    // application plugin and jvmToolchain(25).
    alias(libs.plugins.katalystApp)
}

dependencies {
    implementation(libs.katalyst.starter.web)
    implementation(libs.katalyst.starter.engine.netty)
    implementation(libs.katalyst.starter.persistence)
    implementation(libs.katalyst.starter.migrations)
    implementation(libs.katalyst.starter.scheduler)

    // Feature modules
    implementation(project(":boshi-server:boshi-auth"))
    implementation(project(":boshi-server:boshi-domain"))
    implementation(project(":boshi-server:boshi-application"))
    implementation(project(":boshi-server:boshi-api"))
    implementation(project(":boshi-server:boshi-storage"))
    implementation(project(":boshi-server:boshi-smtp-transport"))
    implementation(project(":boshi-server:boshi-smtp-server"))
    implementation(project(":boshi-server:boshi-dns"))
    implementation(project(":boshi-server:boshi-scheduler"))
    implementation(project(":boshi-server:boshi-observability"))

    // Testing
    testImplementation(libs.katalyst.starter.test)
    testImplementation(libs.kotest.runner.junit5)
    testImplementation(libs.kotest.assertions.core)
    testImplementation(libs.mockk)
}

application {
    mainClass.set("com.ead.boshi.app.ApplicationKt")
}

katalyst {
    scanPackages = listOf("com.ead.boshi")
    native {
        enabled.set(true)
        buildArgs.add("--exact-reachability-metadata")
    }
    testScanPackages = listOf("com.ead.boshi")
}

// PostgreSQL is the only runtime database. H2 remains available to JVM tests.
configurations.runtimeClasspath {
    exclude(group = "com.h2database", module = "h2")
}
