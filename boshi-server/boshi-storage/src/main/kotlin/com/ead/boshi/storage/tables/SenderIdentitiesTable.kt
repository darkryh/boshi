package com.ead.boshi.storage.tables

import com.ead.boshi.storage.records.SenderIdentityRecord
import io.github.darkryh.katalyst.core.persistence.Table
import io.github.darkryh.katalyst.core.persistence.mapping
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable

object SenderIdentitiesTable : LongIdTable(DatabaseSchemas.mailTable("sender_identities")), Table<Long, SenderIdentityRecord> {
    val projectId = varchar("project_id", 128).index()
    val email = varchar("email", 255).nullable().index()
    val domain = varchar("domain", 255).index()
    val displayName = varchar("display_name", 255).nullable()
    val status = varchar("status", 32).index()
    val createdAtMillis = long("created_at_millis")
    val updatedAtMillis = long("updated_at_millis").index()

    init {
        index(false, projectId, email)
        index(false, projectId, domain)
    }

    override val mapping = mapping<Long, SenderIdentityRecord> {
        generatedId(id, SenderIdentityRecord::id)
        field(projectId, SenderIdentityRecord::projectId)
        field(email, SenderIdentityRecord::email)
        field(domain, SenderIdentityRecord::domain)
        field(displayName, SenderIdentityRecord::displayName)
        field(status, SenderIdentityRecord::status)
        field(createdAtMillis, SenderIdentityRecord::createdAtMillis)
        field(updatedAtMillis, SenderIdentityRecord::updatedAtMillis)

        construct {
            SenderIdentityRecord(
                id = this[id],
                projectId = this[projectId],
                email = this[email],
                domain = this[domain],
                displayName = this[displayName],
                status = this[status],
                createdAtMillis = this[createdAtMillis],
                updatedAtMillis = this[updatedAtMillis]
            )
        }
    }
}
