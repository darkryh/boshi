plugins {
    alias(libs.plugins.katalystAot)
    kotlin("jvm")
}

dependencies {
    implementation(libs.katalyst.starter.core)
    implementation(libs.katalyst.starter.persistence)
    implementation(project(":boshi-server:boshi-domain"))

    testImplementation(libs.katalyst.starter.test)
    testImplementation(libs.kotest.runner.junit5)
    testImplementation(libs.kotest.assertions.core)
    testImplementation(libs.mockk)
}
