package com.ead.boshi.application.usecases

import com.ead.boshi.application.config.AdminConfig
import com.ead.boshi.application.ports.Clock
import com.ead.boshi.application.ports.ProjectApiKeyRepository
import com.ead.boshi.application.ports.ProjectRepository
import com.ead.boshi.domain.Project
import com.ead.boshi.domain.ProjectApiKey
import com.ead.boshi.domain.ProjectStatus
import com.ead.boshi.domain.UnauthorizedAdminApiKeyException
import io.github.darkryh.katalyst.core.component.Service
import java.security.SecureRandom
import java.util.Base64

data class CreateProjectCommand(
    val projectKey: String,
    val name: String
)

data class ProjectResult(
    val projectId: String,
    val projectKey: String,
    val name: String,
    val status: String
)

data class CreateProjectApiKeyCommand(
    val projectId: String,
    val name: String
)

data class CreatedProjectApiKeyResult(
    val projectId: String,
    val name: String,
    val key: String,
    val prefix: String
)

class AuthenticateAdminApiKeyUseCase(
    private val adminConfig: AdminConfig
) : Service {
    fun execute(rawApiKey: String?) {
        if (rawApiKey.isNullOrBlank()) throw UnauthorizedAdminApiKeyException()
        if (!ApiKeyHasher.matches(rawApiKey, adminConfig.apiKey)) {
            throw UnauthorizedAdminApiKeyException()
        }
    }
}

class CreateProjectUseCase(
    private val projectRepository: ProjectRepository,
    private val clock: Clock
) : Service {
    suspend fun execute(command: CreateProjectCommand): ProjectResult = transactionManager.transaction {
        require(projectRepository.findByProjectKey(command.projectKey) == null) {
            "Project already exists: ${command.projectKey}"
        }
        val now = clock.nowMillis()
        val project = projectRepository.save(
            Project(
                projectId = "prj_${RandomTokenGenerator.token(18)}",
                projectKey = command.projectKey,
                name = command.name,
                status = ProjectStatus.Active,
                createdAtMillis = now,
                updatedAtMillis = now
            )
        )
        ProjectResult(
            projectId = project.projectId,
            projectKey = project.projectKey,
            name = project.name,
            status = project.status.name
        )
    }
}

class CreateProjectApiKeyUseCase(
    private val projectRepository: ProjectRepository,
    private val apiKeyRepository: ProjectApiKeyRepository,
    private val clock: Clock
) : Service {
    suspend fun execute(command: CreateProjectApiKeyCommand): CreatedProjectApiKeyResult = transactionManager.transaction {
        val project = projectRepository.findByProjectId(command.projectId)
            ?: throw IllegalArgumentException("Project not found: ${command.projectId}")
        require(project.status == ProjectStatus.Active) { "Project is not active" }
        require(command.name.isNotBlank()) { "API key name is required" }
        val rawKey = "boshi_live_${RandomTokenGenerator.token(32)}"
        val prefix = rawKey.take(18)
        apiKeyRepository.save(
            ProjectApiKey(
                projectId = project.projectId,
                keyPrefix = prefix,
                keyHash = ApiKeyHasher.sha256(rawKey),
                name = command.name,
                createdAtMillis = clock.nowMillis()
            )
        )
        CreatedProjectApiKeyResult(
            projectId = project.projectId,
            name = command.name,
            key = rawKey,
            prefix = prefix
        )
    }
}

private object RandomTokenGenerator {
    private val random = SecureRandom()
    private val encoder = Base64.getUrlEncoder().withoutPadding()

    fun token(bytes: Int): String {
        val data = ByteArray(bytes)
        random.nextBytes(data)
        return encoder.encodeToString(data)
    }
}
