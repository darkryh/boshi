package com.ead.boshi.storage.migrations

import io.github.darkryh.katalyst.config.DatabaseConfig
import io.github.darkryh.katalyst.database.DatabaseFactory
import io.github.darkryh.katalyst.migrations.options.MigrationOptions
import io.github.darkryh.katalyst.migrations.runner.MigrationRunner
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.migration.jdbc.MigrationUtils
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.testcontainers.containers.PostgreSQLContainer
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.utility.DockerImageName

@Testcontainers(disabledWithoutDocker = true)
class PostgresMigrationIntegrationTest {
    @Test
    fun `baseline migration leaves real PostgreSQL structurally valid`() {
        val factory = DatabaseFactory.create(
            DatabaseConfig(
                url = postgres.jdbcUrl,
                driver = postgres.driverClassName,
                username = postgres.username,
                password = postgres.password
            )
        )
        try {
            MigrationRunner(factory, MigrationOptions()).runMigrations(listOf(V1BaselineMailSchema()))

            val pending = transaction(factory.database) {
                MigrationUtils.statementsRequiredForDatabaseMigration(
                    *V1BaselineMailSchema.TABLES,
                    withLogs = false
                )
            }
            if (pending.isNotEmpty()) {
                System.err.println("Pending PostgreSQL DDL after baseline migration:")
                pending.forEach(System.err::println)
            }
            assertTrue(pending.isEmpty(), "Pending PostgreSQL DDL:\n${pending.joinToString("\n")}")
        } finally {
            factory.close()
        }
    }

    companion object {
        @Container
        @JvmStatic
        val postgres = KPostgreSQLContainer("postgres:17-alpine")
    }
}

class KPostgreSQLContainer(image: String) :
    PostgreSQLContainer<KPostgreSQLContainer>(DockerImageName.parse(image))
