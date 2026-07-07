plugins {
    // The single Katalyst consumer plugin applies Kotlin JVM, kotlinx.serialization, the
    // application plugin and jvmToolchain(21). The version is used when resolving from Maven
    // Central; the composite includeBuild (settings.gradle.kts) takes precedence when the local
    // katalyst checkout is present.
    id("io.github.darkryh.katalyst") version "1.0.0-alpha02"
    id("com.gradleup.shadow") version "9.4.2"
}

// Present only when the local katalyst checkout is composite-included (see settings.gradle.kts).
// katalyst-tui is not published to Maven Central, so the embedded inspector is dev-machine-only.
val katalystCheckout = file("$rootDir/../../../Libraries/Backend/katalyst")

dependencies {
    implementation(libs.katalyst.starter.web)
    implementation(libs.katalyst.starter.engine.netty)
    implementation(libs.katalyst.starter.persistence)
    implementation(libs.katalyst.starter.migrations)
    implementation(libs.katalyst.starter.scheduler)

    // Zero-config observability: katalyst-telemetry on the runtime classpath auto-attaches the
    // bounded in-process telemetry layer (loopback /snapshot + /stream) that the TUI inspector
    // reads. Opt out with -Dkatalyst.telemetry.enabled=false.
    runtimeOnly(libs.katalyst.telemetry)
    if (katalystCheckout.exists()) {
        // Embedded inspector: with katalyst-tui on the runtime classpath the Dispatch TUI becomes
        // the default console when the app runs in a real terminal; without a TTY it falls back to
        // plain logs. Opt out with -Dkatalyst.tui.enabled=false.
        runtimeOnly(libs.katalyst.tui)
    }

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
