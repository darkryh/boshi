package com.ead.boshi.storage.tables

import com.ead.boshi.storage.records.ProjectRecord
import io.github.darkryh.katalyst.core.persistence.Table
import io.github.darkryh.katalyst.core.persistence.mapping
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable

object ProjectsTable : LongIdTable(DatabaseSchemas.mailTable("projects")), Table<Long, ProjectRecord> {
    val projectId = varchar("project_id", 128).uniqueIndex()
    val projectKey = varchar("project_key", 64).uniqueIndex()
    val name = varchar("name", 255)
    val status = varchar("status", 32).index()
    val createdAtMillis = long("created_at_millis").index()
    val updatedAtMillis = long("updated_at_millis").index()

    override val mapping = mapping<Long, ProjectRecord> {
        generatedId(id, ProjectRecord::id)
        field(projectId, ProjectRecord::projectId)
        field(projectKey, ProjectRecord::projectKey)
        field(name, ProjectRecord::name)
        field(status, ProjectRecord::status)
        field(createdAtMillis, ProjectRecord::createdAtMillis)
        field(updatedAtMillis, ProjectRecord::updatedAtMillis)

        construct {
            ProjectRecord(
                id = this[id],
                projectId = this[projectId],
                projectKey = this[projectKey],
                name = this[name],
                status = this[status],
                createdAtMillis = this[createdAtMillis],
                updatedAtMillis = this[updatedAtMillis]
            )
        }
    }
}
