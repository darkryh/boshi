package com.ead.boshi.storage.tables

import com.ead.boshi.storage.records.ProjectApiKeyRecord
import io.github.darkryh.katalyst.core.persistence.Table
import io.github.darkryh.katalyst.core.persistence.mapping
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable

object ProjectApiKeysTable : LongIdTable(DatabaseSchemas.mailTable("project_api_keys")), Table<Long, ProjectApiKeyRecord> {
    val projectId = varchar("project_id", 128).index()
    val keyPrefix = varchar("key_prefix", 64).index()
    val keyHash = varchar("key_hash", 64).uniqueIndex()
    val name = varchar("name", 255)
    val status = varchar("status", 32).index()
    val createdAtMillis = long("created_at_millis").index()
    val lastUsedAtMillis = long("last_used_at_millis").nullable()
    val revokedAtMillis = long("revoked_at_millis").nullable()

    override val mapping = mapping<Long, ProjectApiKeyRecord> {
        generatedId(id, ProjectApiKeyRecord::id)
        field(projectId, ProjectApiKeyRecord::projectId)
        field(keyPrefix, ProjectApiKeyRecord::keyPrefix)
        field(keyHash, ProjectApiKeyRecord::keyHash)
        field(name, ProjectApiKeyRecord::name)
        field(status, ProjectApiKeyRecord::status)
        field(createdAtMillis, ProjectApiKeyRecord::createdAtMillis)
        field(lastUsedAtMillis, ProjectApiKeyRecord::lastUsedAtMillis)
        field(revokedAtMillis, ProjectApiKeyRecord::revokedAtMillis)

        construct {
            ProjectApiKeyRecord(
                id = this[id],
                projectId = this[projectId],
                keyPrefix = this[keyPrefix],
                keyHash = this[keyHash],
                name = this[name],
                status = this[status],
                createdAtMillis = this[createdAtMillis],
                lastUsedAtMillis = this[lastUsedAtMillis],
                revokedAtMillis = this[revokedAtMillis]
            )
        }
    }
}
