plugins {
    alias(libs.plugins.katalystApp)
}

application { mainClass.set("com.ead.playground.DemoKt") }

dependencies {
    implementation(libs.katalyst.starter.web)
    implementation(libs.katalyst.starter.engine.netty)
    implementation(libs.katalyst.starter.persistence)
    implementation(libs.katalyst.starter.migrations)
    implementation(project(":boshi-server:boshi-domain"))
    implementation(project(":boshi-server:boshi-application"))
    implementation(project(":boshi-server:boshi-smtp-transport"))
    implementation(project(":boshi-server:boshi-dns"))
    implementation(project(":boshi-server:boshi-mail-renderer"))
    testImplementation(libs.testcontainers.junit.jupiter)
    testImplementation(libs.katalyst.starter.test)
    testImplementation("org.junit.jupiter:junit-jupiter:6.1.2")
    testRuntimeOnly("org.junit.jupiter:junit-jupiter-engine:6.1.2")
}

katalyst {
    scanPackages = listOf("com.ead.playground")
    testScanPackages = listOf("com.ead.playground")
    native {
        enabled.set(true)
        buildArgs.addAll("--exact-reachability-metadata", "--enable-url-protocols=https")
    }
}

// PostgreSQL is the only runtime database. H2 remains available to JVM tests.
configurations.runtimeClasspath {
    exclude(group = "com.h2database", module = "h2")
}
