plugins {
    kotlin("jvm")
}

dependencies {
    implementation(libs.katalyst.starter.core)
    implementation(project(":boshi-server:boshi-domain"))
    implementation(project(":boshi-server:boshi-application"))
    implementation(project(":boshi-server:boshi-dns"))

    testImplementation(libs.katalyst.starter.test)
    testImplementation("org.junit.jupiter:junit-jupiter:5.10.2")
    testRuntimeOnly("org.junit.jupiter:junit-jupiter-engine:5.10.2")
    testImplementation(libs.kotest.runner.junit5)
    testImplementation(libs.kotest.assertions.core)
    testImplementation(libs.mockk)
}
