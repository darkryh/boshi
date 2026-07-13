package com.ead.boshi.storage.migrations

import io.github.darkryh.katalyst.config.DatabaseConfig
import io.github.darkryh.katalyst.database.DatabaseFactory
import io.github.darkryh.katalyst.migrations.options.MigrationOptions
import io.github.darkryh.katalyst.migrations.runner.MigrationRunner
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.migration.jdbc.MigrationUtils
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.testcontainers.containers.PostgreSQLContainer
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.utility.DockerImageName
import java.sql.DriverManager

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
            DriverManager.getConnection(postgres.jdbcUrl, postgres.username, postgres.password).use { connection ->
                fun catalogNames(sql: String): Set<String> = connection.createStatement().use { statement ->
                    statement.executeQuery(sql).use { result ->
                        buildSet {
                            while (result.next()) add(result.getString(1))
                        }
                    }
                }

                assertEquals(
                    EXPECTED_TABLES,
                    catalogNames("SELECT table_name FROM information_schema.tables WHERE table_schema = 'service_mail'")
                )
                assertEquals(
                    EXPECTED_SEQUENCES,
                    catalogNames("SELECT sequence_name FROM information_schema.sequences WHERE sequence_schema = 'service_mail'")
                )
                assertTrue(
                    catalogNames("SELECT sequence_name FROM information_schema.sequences WHERE sequence_schema = 'public'").isEmpty(),
                    "Boshi identity sequences must not leak into the public schema"
                )
            }

            // Exposed 1.3.0 reports a paired qualified-create/unqualified-drop for correctly placed
            // PostgreSQL sequences. The catalog assertions above prove their authoritative location.
            val unexpected = pending.filterNot { statement ->
                EXPECTED_SEQUENCES.any { sequence ->
                    statement.startsWith("CREATE SEQUENCE IF NOT EXISTS \"service_mail.$sequence\"") ||
                        statement == "DROP SEQUENCE IF EXISTS $sequence"
                }
            }
            assertTrue(unexpected.isEmpty(), "Pending non-sequence PostgreSQL DDL:\n${unexpected.joinToString("\n")}")
        } finally {
            factory.close()
        }
    }

    companion object {
        private val EXPECTED_TABLES = setOf(
            "projects",
            "project_api_keys",
            "sender_identities",
            "email_templates",
            "email_template_versions",
            "email_messages",
            "email_recipients",
            "delivery_attempts",
            "domain_delivery_states",
            "mx_records",
            "suppression_entries"
        )
        private val EXPECTED_SEQUENCES = EXPECTED_TABLES.mapTo(linkedSetOf()) { "${it}_id_seq" }

        @Container
        @JvmStatic
        val postgres = KPostgreSQLContainer("postgres:17-alpine")
    }
}

class KPostgreSQLContainer(image: String) :
    PostgreSQLContainer<KPostgreSQLContainer>(DockerImageName.parse(image))
