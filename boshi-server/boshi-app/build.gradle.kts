plugins {
    // The single Katalyst consumer plugin applies Kotlin JVM, kotlinx.serialization, the
    // application plugin and jvmToolchain(21). It is resolved from Maven Central.
    id("io.github.darkryh.katalyst") version "1.0.0-alpha05"
    id("com.gradleup.shadow") version "9.6.0"
}

dependencies {
    implementation(libs.katalyst.starter.web)
    implementation(libs.katalyst.starter.engine.netty)
    implementation(libs.katalyst.starter.persistence)
    implementation(libs.katalyst.starter.migrations)
    implementation(libs.katalyst.starter.scheduler)

    // Published observability starter auto-attaches the loopback telemetry server and embedded TUI.
    // In a non-TTY process it keeps normal logs; disable either with KATALYST_* environment flags.
    runtimeOnly(libs.katalyst.starter.observability)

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

// Configure ShadowJar for fat JAR creation
tasks.shadowJar {
    // Make the shadow JAR the default artifact name so launch scripts that
    // expect build/libs/boshi-app-<version>.jar pick up the fat JAR.
    archiveClassifier.set("")

    // Merge service files (important for Ktor and other frameworks)
    mergeServiceFiles()

    // Exclude unnecessary files to reduce JAR size
    exclude("META-INF/maven/**")
    exclude("META-INF/proguard/**")
    exclude("META-INF/versions/**")
    exclude("**/module-info.class")
    // dnsjava's JVM-wide resolver (JEP 418) is a Java-18 multi-release class stripped
    // by the versions/** exclude above; its ServiceLoader registration must be stripped
    // with it, or every first InetAddress lookup throws ServiceConfigurationError.
    // Boshi resolves MX records through dnsjava's Lookup API directly, not this SPI.
    exclude("META-INF/services/java.net.spi.InetAddressResolverProvider")

    // Manifest configuration
    manifest {
        attributes(
            "Main-Class" to "com.ead.boshi.app.ApplicationKt",
            "Implementation-Title" to "Boshi SMTP Server",
            "Implementation-Version" to project.version,
            "Created-By" to "Gradle ShadowJar"
        )
    }

    // Use shadowJar as the default JAR
    isZip64 = true
}

// Keep the plain JAR but avoid name clash with the fat JAR
tasks.jar {
    archiveClassifier.set("plain")
}

// Make build task depend on shadowJar
tasks.build {
    dependsOn(tasks.shadowJar)
}
