package com.ead.boshi.storage.migrations

import io.github.darkryh.katalyst.config.DatabaseConfig
import io.github.darkryh.katalyst.database.DatabaseFactory
import io.github.darkryh.katalyst.migrations.options.MigrationOptions
import io.github.darkryh.katalyst.migrations.runner.MigrationRunner
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class V1BaselineMailSchemaTest {
    @Test
    fun `baseline creates the complete schema and records exactly once`() {
        val factory = DatabaseFactory.create(testDatabase())
        try {
            val runner = MigrationRunner(factory, MigrationOptions())
            val migration = V1BaselineMailSchema()

            runner.runMigrations(listOf(migration))
            runner.runMigrations(listOf(migration))

            transaction(factory.database) {
                val tables = exec(
                    "SELECT table_name FROM information_schema.tables " +
                        "WHERE table_schema = 'service_mail'"
                ) { result ->
                    buildSet {
                        while (result.next()) add(result.getString(1))
                    }
                }.orEmpty()
                assertEquals(V1BaselineMailSchema.TABLES.size, tables.size)
                assertTrue(tables.contains("projects"))
                assertTrue(tables.contains("email_messages"))
                assertTrue(tables.contains("email_recipients"))
                assertTrue(tables.contains("delivery_attempts"))

                exec(
                    "SELECT COUNT(*) FROM katalyst_schema_migrations " +
                        "WHERE migration_id = '${V1BaselineMailSchema.ID}'"
                ) { result ->
                    result.next()
                    assertEquals(1, result.getInt(1))
                }
            }
        } finally {
            factory.close()
        }
    }

    private fun testDatabase() = DatabaseConfig(
        url = "jdbc:h2:mem:migration_${System.nanoTime()};DB_CLOSE_DELAY=-1;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE",
        driver = "org.h2.Driver",
        username = "sa",
        password = ""
    )

}
