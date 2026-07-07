package com.ead.boshi.storage.tables

import com.ead.boshi.storage.records.EmailTemplateRecord
import io.github.darkryh.katalyst.core.persistence.Table
import io.github.darkryh.katalyst.core.persistence.mapping
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable

object EmailTemplatesTable : LongIdTable(DatabaseSchemas.mailTable("email_templates")), Table<Long, EmailTemplateRecord> {
    val projectId = varchar("project_id", 128).index()
    val templateKey = varchar("template_key", 128).index()
    val name = varchar("name", 255)
    val description = text("description").nullable()
    val createdAtMillis = long("created_at_millis")
    val updatedAtMillis = long("updated_at_millis").index()

    init {
        uniqueIndex(projectId, templateKey)
    }

    override val mapping = mapping<Long, EmailTemplateRecord> {
        generatedId(id, EmailTemplateRecord::id)
        field(projectId, EmailTemplateRecord::projectId)
        field(templateKey, EmailTemplateRecord::templateKey)
        field(name, EmailTemplateRecord::name)
        field(description, EmailTemplateRecord::description)
        field(createdAtMillis, EmailTemplateRecord::createdAtMillis)
        field(updatedAtMillis, EmailTemplateRecord::updatedAtMillis)

        construct {
            EmailTemplateRecord(
                id = this[id],
                projectId = this[projectId],
                templateKey = this[templateKey],
                name = this[name],
                description = this[description],
                createdAtMillis = this[createdAtMillis],
                updatedAtMillis = this[updatedAtMillis]
            )
        }
    }
}
