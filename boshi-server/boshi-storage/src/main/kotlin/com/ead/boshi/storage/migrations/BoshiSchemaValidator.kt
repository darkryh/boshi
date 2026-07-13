package com.ead.boshi.storage.migrations

import io.github.darkryh.katalyst.database.DatabaseFactory
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.jetbrains.exposed.v1.migration.jdbc.MigrationUtils

/** Fail-fast structural validation that accounts for Exposed 1.3.0's sequence diff bug. */
object BoshiSchemaValidator {
    val expectedTables: Set<String> = linkedSetOf(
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

    val expectedSequences: Set<String> = expectedTables.mapTo(linkedSetOf()) { "${it}_id_seq" }

    fun validate(databaseFactory: DatabaseFactory) {
        val pendingStatements = transaction(databaseFactory.database) {
            MigrationUtils.statementsRequiredForDatabaseMigration(
                *V1BaselineMailSchema.TABLES,
                withLogs = false
            )
        }
        val unexpectedStatements = pendingStatements.filterNot(::isKnownSequenceFalsePositive)

        val actualTables = queryNames(
            databaseFactory,
            "SELECT table_name FROM information_schema.tables WHERE table_schema = 'service_mail'"
        )
        val actualSequences = queryNames(
            databaseFactory,
            "SELECT sequence_name FROM information_schema.sequences WHERE sequence_schema = 'service_mail'"
        )
        val publicSequences = queryNames(
            databaseFactory,
            "SELECT sequence_name FROM information_schema.sequences WHERE sequence_schema = 'public' " +
                "AND sequence_name LIKE '%_id_seq'"
        )

        check(actualTables == expectedTables) {
            "Boshi table catalog mismatch: expected=$expectedTables actual=$actualTables"
        }
        check(actualSequences == expectedSequences) {
            "Boshi sequence catalog mismatch: expected=$expectedSequences actual=$actualSequences"
        }
        check(publicSequences.isEmpty()) {
            "Boshi identity sequences leaked into the public schema: $publicSequences"
        }
        check(unexpectedStatements.isEmpty()) {
            "Database schema has ${unexpectedStatements.size} unexpected pending statement(s):\n" +
                unexpectedStatements.joinToString("\n")
        }
    }

    private fun queryNames(databaseFactory: DatabaseFactory, sql: String): Set<String> =
        transaction(databaseFactory.database) {
            val names = linkedSetOf<String>()
            exec(sql) { result ->
                while (result.next()) names += result.getString(1)
            }
            names
        }

    private fun isKnownSequenceFalsePositive(statement: String): Boolean =
        expectedSequences.any { sequence ->
            statement.startsWith("CREATE SEQUENCE IF NOT EXISTS \"service_mail.$sequence\"") ||
                statement == "DROP SEQUENCE IF EXISTS $sequence"
        }
}
