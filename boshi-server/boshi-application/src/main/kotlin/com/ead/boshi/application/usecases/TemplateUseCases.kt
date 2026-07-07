package com.ead.boshi.application.usecases

import com.ead.boshi.application.ports.Clock
import com.ead.boshi.application.ports.EmailTemplateRepository
import com.ead.boshi.domain.EmailTemplate
import com.ead.boshi.domain.EmailTemplateVersion
import com.ead.boshi.domain.TemplateVersionStatus
import io.github.darkryh.katalyst.core.component.Service

data class CreateEmailTemplateCommand(
    val projectId: String,
    val key: String,
    val name: String,
    val description: String? = null,
    val subject: String,
    val html: String? = null,
    val text: String? = null
)

data class EmailTemplateResult(
    val key: String,
    val version: Int,
    val status: String
)

class CreateEmailTemplateUseCase(
    private val templateRepository: EmailTemplateRepository,
    private val clock: Clock
) : Service {
    suspend fun execute(command: CreateEmailTemplateCommand): EmailTemplateResult = transactionManager.transaction {
        require(command.projectId.isNotBlank()) { "Project ID is required" }
        require(templateRepository.findByProjectAndKey(command.projectId, command.key) == null) {
            "Template already exists: ${command.key}"
        }
        val now = clock.nowMillis()
        val template = templateRepository.saveTemplate(
            EmailTemplate(
                projectId = command.projectId,
                templateKey = command.key,
                name = command.name,
                description = command.description,
                createdAtMillis = now,
                updatedAtMillis = now
            )
        )
        val version = templateRepository.saveVersion(
            EmailTemplateVersion(
                projectId = command.projectId,
                templateId = requireNotNull(template.id) { "Template must be persisted before version creation" },
                templateKey = template.templateKey,
                version = 1,
                status = TemplateVersionStatus.Active,
                subjectTemplate = command.subject,
                htmlTemplate = command.html,
                textTemplate = command.text,
                createdAtMillis = now,
                activatedAtMillis = now
            )
        )
        EmailTemplateResult(
            key = template.templateKey,
            version = version.version,
            status = version.status.name
        )
    }
}
