package com.ead.boshi.application.ports

import com.ead.boshi.domain.EmailTemplate
import com.ead.boshi.domain.EmailTemplateVersion

interface EmailTemplateRepository {
    fun saveTemplate(template: EmailTemplate): EmailTemplate
    fun saveVersion(version: EmailTemplateVersion): EmailTemplateVersion
    fun findByProjectAndKey(projectId: String, templateKey: String): EmailTemplate?
    fun findActiveVersion(projectId: String, templateKey: String): EmailTemplateVersion?
}
