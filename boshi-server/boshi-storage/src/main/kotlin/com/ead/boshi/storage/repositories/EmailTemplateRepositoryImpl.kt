package com.ead.boshi.storage.repositories

import com.ead.boshi.application.ports.EmailTemplateRepository
import com.ead.boshi.domain.EmailTemplate
import com.ead.boshi.domain.EmailTemplateVersion
import com.ead.boshi.domain.TemplateVersionStatus
import com.ead.boshi.storage.mappers.toDomain
import com.ead.boshi.storage.mappers.toRecord
import com.ead.boshi.storage.records.EmailTemplateRecord
import com.ead.boshi.storage.records.EmailTemplateVersionRecord
import com.ead.boshi.storage.tables.EmailTemplatesTable
import com.ead.boshi.storage.tables.EmailTemplateVersionsTable
import io.github.darkryh.katalyst.core.component.Component
import io.github.darkryh.katalyst.repositories.CrudRepository
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.selectAll

class EmailTemplateRecordRepository : CrudRepository<Long, EmailTemplateRecord> {
    override val table: LongIdTable = EmailTemplatesTable
}

class EmailTemplateVersionRecordRepository : CrudRepository<Long, EmailTemplateVersionRecord> {
    override val table: LongIdTable = EmailTemplateVersionsTable
}

class EmailTemplateRepositoryImpl(
    private val templateRecords: EmailTemplateRecordRepository,
    private val versionRecords: EmailTemplateVersionRecordRepository
) : EmailTemplateRepository, Component {
    override fun saveTemplate(template: EmailTemplate): EmailTemplate =
        templateRecords.save(template.toRecord()).toDomain()

    override fun saveVersion(version: EmailTemplateVersion): EmailTemplateVersion =
        versionRecords.save(version.toRecord()).toDomain()

    override fun findByProjectAndKey(projectId: String, templateKey: String): EmailTemplate? =
        EmailTemplatesTable.selectAll()
            .where {
                (EmailTemplatesTable.projectId eq projectId) and
                    (EmailTemplatesTable.templateKey eq templateKey)
            }
            .limit(1)
            .firstOrNull()
            ?.let(templateRecords::map)
            ?.toDomain()

    override fun findActiveVersion(projectId: String, templateKey: String): EmailTemplateVersion? =
        EmailTemplateVersionsTable.selectAll()
            .where {
                (EmailTemplateVersionsTable.projectId eq projectId) and
                    (EmailTemplateVersionsTable.templateKey eq templateKey) and
                    (EmailTemplateVersionsTable.status eq TemplateVersionStatus.Active.name)
            }
            .limit(1)
            .firstOrNull()
            ?.let(versionRecords::map)
            ?.toDomain()
}
