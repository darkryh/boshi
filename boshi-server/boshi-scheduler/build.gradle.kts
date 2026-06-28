plugins {
    kotlin("jvm")
}

dependencies {
    implementation(libs.katalyst.starter.scheduler)
    implementation(libs.katalyst.starter.core)
    implementation(project(":boshi-server:boshi-application"))

    // Testing
    testImplementation(libs.katalyst.starter.test)
    testImplementation(libs.kotest.runner.junit5)
    testImplementation(libs.kotest.assertions.core)
    testImplementation(libs.mockk)
}
