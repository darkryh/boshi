package com.ead.boshi.storage.tables

import com.ead.boshi.storage.records.EmailTemplateVersionRecord
import io.github.darkryh.katalyst.core.persistence.Table
import io.github.darkryh.katalyst.core.persistence.mapping
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable

object EmailTemplateVersionsTable : LongIdTable(DatabaseSchemas.mailTable("email_template_versions")), Table<Long, EmailTemplateVersionRecord> {
    val projectId = varchar("project_id", 128).index()
    val templateId = long("template_id").index()
    val templateKey = varchar("template_key", 128).index()
    val version = integer("version")
    val status = varchar("status", 32).index()
    val subjectTemplate = varchar("subject_template", 500)
    val htmlTemplate = text("html_template").nullable()
    val textTemplate = text("text_template").nullable()
    val requiredVariablesJson = text("required_variables_json").nullable()
    val createdAtMillis = long("created_at_millis")
    val activatedAtMillis = long("activated_at_millis").nullable()

    init {
        uniqueIndex(templateId, version)
        index(false, projectId, templateKey, status)
    }

    override val mapping = mapping<Long, EmailTemplateVersionRecord> {
        generatedId(id, EmailTemplateVersionRecord::id)
        field(projectId, EmailTemplateVersionRecord::projectId)
        field(templateId, EmailTemplateVersionRecord::templateId)
        field(templateKey, EmailTemplateVersionRecord::templateKey)
        field(version, EmailTemplateVersionRecord::version)
        field(status, EmailTemplateVersionRecord::status)
        field(subjectTemplate, EmailTemplateVersionRecord::subjectTemplate)
        field(htmlTemplate, EmailTemplateVersionRecord::htmlTemplate)
        field(textTemplate, EmailTemplateVersionRecord::textTemplate)
        field(requiredVariablesJson, EmailTemplateVersionRecord::requiredVariablesJson)
        field(createdAtMillis, EmailTemplateVersionRecord::createdAtMillis)
        field(activatedAtMillis, EmailTemplateVersionRecord::activatedAtMillis)

        construct {
            EmailTemplateVersionRecord(
                id = this[id],
                projectId = this[projectId],
                templateId = this[templateId],
                templateKey = this[templateKey],
                version = this[version],
                status = this[status],
                subjectTemplate = this[subjectTemplate],
                htmlTemplate = this[htmlTemplate],
                textTemplate = this[textTemplate],
                requiredVariablesJson = this[requiredVariablesJson],
                createdAtMillis = this[createdAtMillis],
                activatedAtMillis = this[activatedAtMillis]
            )
        }
    }
}
