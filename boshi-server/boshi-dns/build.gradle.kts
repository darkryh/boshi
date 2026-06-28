plugins {
    kotlin("jvm")
}

dependencies {
    implementation(libs.katalyst.starter.core)
    implementation(project(":boshi-server:boshi-domain"))
    implementation(project(":boshi-server:boshi-application"))
    implementation("dnsjava:dnsjava:3.5.2")

    testImplementation(libs.katalyst.starter.test)
    testImplementation(libs.kotest.runner.junit5)
    testImplementation(libs.kotest.assertions.core)
    testImplementation(libs.mockk)
}
