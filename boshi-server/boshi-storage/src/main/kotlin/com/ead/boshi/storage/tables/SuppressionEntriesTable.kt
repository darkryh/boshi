package com.ead.boshi.storage.tables

import com.ead.boshi.storage.records.SuppressionEntryRecord
import io.github.darkryh.katalyst.core.persistence.Table
import io.github.darkryh.katalyst.core.persistence.mapping
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable

object SuppressionEntriesTable : LongIdTable(DatabaseSchemas.mailTable("suppression_entries")), Table<Long, SuppressionEntryRecord> {
    val projectId = varchar("project_id", 128).index()
    val email = varchar("email", 255).index()
    val reason = varchar("reason", 64)
    val sourceName = varchar("source", 255)
    val createdAtMillis = long("created_at_millis").index()
    val expiresAtMillis = long("expires_at_millis").nullable().index()

    init {
        index(false, projectId, email, expiresAtMillis)
    }

    override val mapping = mapping<Long, SuppressionEntryRecord> {
        generatedId(id, SuppressionEntryRecord::id)
        field(projectId, SuppressionEntryRecord::projectId)
        field(email, SuppressionEntryRecord::email)
        field(reason, SuppressionEntryRecord::reason)
        field(sourceName, SuppressionEntryRecord::source)
        field(createdAtMillis, SuppressionEntryRecord::createdAtMillis)
        field(expiresAtMillis, SuppressionEntryRecord::expiresAtMillis)

        construct {
            SuppressionEntryRecord(
                id = this[id],
                projectId = this[projectId],
                email = this[email],
                reason = this[reason],
                source = this[sourceName],
                createdAtMillis = this[createdAtMillis],
                expiresAtMillis = this[expiresAtMillis]
            )
        }
    }
}
