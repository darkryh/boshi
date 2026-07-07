package com.ead.boshi.domain

data class Project(
    val id: Long? = null,
    val projectId: String,
    val projectKey: String,
    val name: String,
    val status: ProjectStatus = ProjectStatus.Active,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
) {
    init {
        require(projectId.isNotBlank()) { "Project ID cannot be blank" }
        require(projectId.length <= 128) { "Project ID too long" }
        require(projectKey.matches(projectKeyPattern)) { "Invalid project key" }
        require(name.isNotBlank()) { "Project name cannot be blank" }
        require(name.length <= 255) { "Project name too long" }
    }

    companion object {
        private val projectKeyPattern = Regex("^[a-z][a-z0-9_-]{1,63}$")
    }
}

data class ProjectApiKey(
    val id: Long? = null,
    val projectId: String,
    val keyPrefix: String,
    val keyHash: String,
    val name: String,
    val status: ApiKeyStatus = ApiKeyStatus.Active,
    val createdAtMillis: Long,
    val lastUsedAtMillis: Long? = null,
    val revokedAtMillis: Long? = null
) {
    init {
        require(projectId.isNotBlank()) { "Project ID cannot be blank" }
        require(keyPrefix.isNotBlank()) { "API key prefix cannot be blank" }
        require(keyPrefix.length <= 64) { "API key prefix too long" }
        require(keyHash.matches(sha256Pattern)) { "API key hash must be a SHA-256 hex digest" }
        require(name.isNotBlank()) { "API key name cannot be blank" }
        require(name.length <= 255) { "API key name too long" }
    }

    companion object {
        private val sha256Pattern = Regex("^[a-f0-9]{64}$")
    }
}

data class SenderIdentity(
    val id: Long? = null,
    val projectId: String,
    val email: EmailAddress? = null,
    val domain: String,
    val displayName: String? = null,
    val status: SenderIdentityStatus = SenderIdentityStatus.Pending,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
) {
    init {
        require(projectId.isNotBlank()) { "Project ID cannot be blank" }
        require(domain.matches(domainPattern)) { "Invalid sender identity domain" }
        require(displayName == null || !displayName.hasHeaderBreak()) {
            "Sender identity display name cannot contain CR or LF"
        }
        require(displayName == null || displayName.length <= 255) { "Sender identity display name too long" }
    }

    fun authorizes(sender: EmailAddress): Boolean {
        if (status != SenderIdentityStatus.Active) return false
        if (email != null) return email.value.equals(sender.value, ignoreCase = true)
        return domain.equals(sender.domain, ignoreCase = true)
    }

    companion object {
        private val domainPattern = Regex("^[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")
    }
}

data class EmailTemplate(
    val id: Long? = null,
    val projectId: String,
    val templateKey: String,
    val name: String,
    val description: String? = null,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
) {
    init {
        require(projectId.isNotBlank()) { "Project ID cannot be blank" }
        require(templateKey.matches(templateKeyPattern)) { "Invalid template key" }
        require(name.isNotBlank()) { "Template name cannot be blank" }
        require(name.length <= 255) { "Template name too long" }
        require(description == null || description.length <= 2_000) { "Template description too long" }
    }

    companion object {
        private val templateKeyPattern = Regex("^[A-Za-z][A-Za-z0-9_.-]{1,127}$")
    }
}

data class EmailTemplateVersion(
    val id: Long? = null,
    val projectId: String,
    val templateId: Long,
    val templateKey: String,
    val version: Int,
    val status: TemplateVersionStatus,
    val subjectTemplate: String,
    val htmlTemplate: String? = null,
    val textTemplate: String? = null,
    val requiredVariablesJson: String? = null,
    val createdAtMillis: Long,
    val activatedAtMillis: Long? = null
) {
    init {
        require(projectId.isNotBlank()) { "Project ID cannot be blank" }
        require(templateId > 0) { "Template ID must be persisted" }
        require(version > 0) { "Template version must be positive" }
        EmailContent(subjectTemplate, htmlTemplate.orEmpty(), textTemplate)
    }
}

enum class ProjectStatus {
    Active,
    Disabled
}

enum class ApiKeyStatus {
    Active,
    Revoked
}

enum class SenderIdentityStatus {
    Pending,
    Active,
    Disabled
}

enum class TemplateVersionStatus {
    Draft,
    Active,
    Archived
}
