package com.ead.boshi.storage.migrations

import com.ead.boshi.storage.tables.DatabaseSchemas
import com.ead.boshi.storage.tables.DeliveryAttemptsTable
import com.ead.boshi.storage.tables.DomainDeliveryStatesTable
import com.ead.boshi.storage.tables.EmailMessagesTable
import com.ead.boshi.storage.tables.EmailRecipientsTable
import com.ead.boshi.storage.tables.EmailTemplatesTable
import com.ead.boshi.storage.tables.EmailTemplateVersionsTable
import com.ead.boshi.storage.tables.MxRecordsTable
import com.ead.boshi.storage.tables.ProjectApiKeysTable
import com.ead.boshi.storage.tables.ProjectsTable
import com.ead.boshi.storage.tables.SenderIdentitiesTable
import com.ead.boshi.storage.tables.SuppressionEntriesTable
import io.github.darkryh.katalyst.migrations.KatalystMigration
import org.jetbrains.exposed.v1.core.Schema
import org.jetbrains.exposed.v1.jdbc.SchemaUtils

/**
 * Records the schema that predates Boshi's migration history.
 *
 * This migration is deliberately idempotent: on the existing private deployment it records and
 * completes any missing baseline objects; on a fresh database it creates the complete v1 schema.
 * Never edit this class after it has shipped. Add a new migration instead.
 */
class V1BaselineMailSchema : KatalystMigration {
    override val id: String = ID
    override val description: String = "Create the Boshi v1 mail schema baseline"
    override val checksum: String = CHECKSUM

    override fun up() {
        SchemaUtils.createSchema(Schema(DatabaseSchemas.Mail))
        SchemaUtils.create(*TABLES)
    }

    companion object {
        const val ID: String = "1_baseline_mail_schema"
        const val CHECKSUM: String = "boshi-mail-schema-v1-20260713"

        val TABLES: Array<org.jetbrains.exposed.v1.core.Table> = arrayOf(
            ProjectsTable,
            ProjectApiKeysTable,
            SenderIdentitiesTable,
            EmailTemplatesTable,
            EmailTemplateVersionsTable,
            EmailMessagesTable,
            EmailRecipientsTable,
            DeliveryAttemptsTable,
            DomainDeliveryStatesTable,
            MxRecordsTable,
            SuppressionEntriesTable
        )
    }
}
