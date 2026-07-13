plugins {
    kotlin("jvm")
    kotlin("plugin.serialization")
}

dependencies {
    implementation(libs.katalyst.starter.web)
    implementation(libs.katalyst.starter.persistence)
    implementation(project(":boshi-server:boshi-application"))
    implementation(project(":boshi-server:boshi-scheduler"))
    implementation(project(":boshi-server:boshi-smtp-server"))

    testImplementation(libs.katalyst.starter.test)
    testImplementation(libs.kotest.runner.junit5)
    testImplementation(libs.kotest.assertions.core)
}
