plugins {
    kotlin("jvm")
}

dependencies {
    implementation(libs.katalyst.starter.core)
    implementation(libs.katalyst.starter.web)
    implementation(project(":boshi-server:boshi-application"))
    implementation(project(":boshi-server:boshi-domain"))

    testImplementation(libs.katalyst.starter.test)
    testImplementation("org.junit.jupiter:junit-jupiter:6.1.2")
    testRuntimeOnly("org.junit.jupiter:junit-jupiter-engine:6.1.2")
    testImplementation(libs.kotest.runner.junit5)
    testImplementation(libs.kotest.assertions.core)
}
