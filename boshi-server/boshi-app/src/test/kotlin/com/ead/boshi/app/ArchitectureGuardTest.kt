package com.ead.boshi.app

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.name
import kotlin.io.path.readText

class ArchitectureGuardTest {
    private val repoRoot: Path = findRepoRoot()

    @Test
    fun `direct mx server does not reintroduce relay concepts`() {
        val forbidden = listOf("RelayConfig", "DeliveryMode.Relay", "SMTP_RELAY")
        val offenders = sourceFiles()
            .filterNot { it.toString().contains("production-testing-and-cleanup-plan.md") }
            .filterNot { it.fileName.toString() == "ArchitectureGuardTest.kt" }
            .flatMap { file -> forbidden.filter { file.readText().contains(it) }.map { "${file}: $it" } }

        assertTrue(offenders.isEmpty(), "Forbidden relay concepts found:\n${offenders.joinToString("\n")}")
    }

    @Test
    fun `domain does not import infrastructure frameworks`() {
        val forbidden = listOf("io.ktor", "org.jetbrains.exposed", "io.github.darkryh.katalyst.repositories")
        val offenders = Files.walk(repoRoot.resolve("boshi-server/boshi-domain/src/main/kotlin")).use { paths ->
            paths.filter { Files.isRegularFile(it) }
                .flatMap { file -> forbidden.filter { file.readText().contains(it) }.map { "${file}: $it" }.stream() }
                .toList()
        }

        assertTrue(offenders.isEmpty(), "Domain imports infrastructure:\n${offenders.joinToString("\n")}")
    }

    @Test
    fun `old prototype modules are not active`() {
        val settings = repoRoot.resolve("settings.gradle.kts").readText()
        assertFalse(settings.contains("boshi-core"))
        assertFalse(settings.contains(":boshi-server:boshi-smtp\")"))
    }

    private fun sourceFiles(): List<Path> =
        Files.walk(repoRoot).use { paths ->
            paths.filter { Files.isRegularFile(it) }
                .filter { it.name.endsWith(".kt") || it.name.endsWith(".kts") || it.name.endsWith(".yaml") || it.name.endsWith(".md") }
                .toList()
                .filterNot { it.toString().contains("/build/") }
        }

    private fun findRepoRoot(): Path {
        var current = Path.of("").toAbsolutePath()
        while (current.parent != null) {
            if (Files.exists(current.resolve("settings.gradle.kts"))) return current
            current = current.parent
        }
        error("Could not locate repository root")
    }
}
