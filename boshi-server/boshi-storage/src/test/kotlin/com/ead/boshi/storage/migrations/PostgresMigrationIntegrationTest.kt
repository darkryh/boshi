package com.ead.boshi.storage.migrations

import io.github.darkryh.katalyst.config.DatabaseConfig
import io.github.darkryh.katalyst.database.DatabaseFactory
import io.github.darkryh.katalyst.migrations.options.MigrationOptions
import io.github.darkryh.katalyst.migrations.runner.MigrationRunner
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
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
            val migrations = BoshiMigrationCatalog.migrations()
            MigrationRunner(factory, MigrationOptions()).runMigrations(migrations)
            BoshiSchemaValidator.validate(factory)

            DriverManager.getConnection(postgres.jdbcUrl, postgres.username, postgres.password).use { connection ->
                fun catalogNames(sql: String): Set<String> = connection.createStatement().use { statement ->
                    statement.executeQuery(sql).use { result ->
                        buildSet {
                            while (result.next()) add(result.getString(1))
                        }
                    }
                }

                assertEquals(
                    BoshiSchemaValidator.expectedTables,
                    catalogNames("SELECT table_name FROM information_schema.tables WHERE table_schema = 'service_mail'")
                )
                assertEquals(
                    BoshiSchemaValidator.expectedSequences,
                    catalogNames("SELECT sequence_name FROM information_schema.sequences WHERE sequence_schema = 'service_mail'")
                )

                connection.createStatement().use { statement ->
                    statement.execute("CREATE TABLE service_mail.workflow_validation_probe (id BIGINT PRIMARY KEY)")
                }
                try {
                    assertThrows(IllegalStateException::class.java) {
                        BoshiSchemaValidator.validate(factory)
                    }
                } finally {
                    connection.createStatement().use { statement ->
                        statement.execute("DROP TABLE service_mail.workflow_validation_probe")
                    }
                }
                BoshiSchemaValidator.validate(factory)
            }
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
