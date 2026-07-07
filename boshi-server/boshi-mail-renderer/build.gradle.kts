plugins {
    kotlin("jvm")
}

dependencies {
    implementation(project(":boshi-server:boshi-domain"))
    implementation(libs.katalyst.starter.core)
    implementation(libs.jakarta.mail.api)
    implementation(libs.angus.mail)
    implementation(libs.utils.mail.dkim)

    testImplementation(libs.katalyst.starter.test)
    testImplementation(libs.kotest.runner.junit5)
    testImplementation(libs.kotest.assertions.core)
    testImplementation("org.junit.jupiter:junit-jupiter:5.10.2")
    testRuntimeOnly("org.junit.jupiter:junit-jupiter-engine:5.10.2")
}
