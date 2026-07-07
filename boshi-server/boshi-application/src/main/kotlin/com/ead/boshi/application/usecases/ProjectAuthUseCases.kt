package com.ead.boshi.application.usecases

import com.ead.boshi.application.ports.ProjectApiKeyRepository
import com.ead.boshi.application.ports.ProjectRepository
import com.ead.boshi.domain.ApiKeyStatus
import com.ead.boshi.domain.ProjectStatus
import com.ead.boshi.domain.UnauthorizedApiKeyException
import io.github.darkryh.katalyst.core.component.Service
import java.security.MessageDigest

data class AuthenticatedProject(
    val projectId: String,
    val projectKey: String,
    val projectName: String
)

class AuthenticateApiKeyUseCase(
    private val apiKeyRepository: ProjectApiKeyRepository,
    private val projectRepository: ProjectRepository
) : Service {
    suspend fun execute(rawApiKey: String?): AuthenticatedProject = transactionManager.transaction {
        if (rawApiKey.isNullOrBlank()) throw UnauthorizedApiKeyException()
        val key = apiKeyRepository.findActiveByHash(ApiKeyHasher.sha256(rawApiKey))
            ?: throw UnauthorizedApiKeyException()
        if (key.status != ApiKeyStatus.Active) throw UnauthorizedApiKeyException()
        val project = projectRepository.findByProjectId(key.projectId)
            ?: throw UnauthorizedApiKeyException()
        if (project.status != ProjectStatus.Active) throw UnauthorizedApiKeyException()
        AuthenticatedProject(
            projectId = project.projectId,
            projectKey = project.projectKey,
            projectName = project.name
        )
    }
}

object ApiKeyHasher {
    fun sha256(content: String): String {
        return sha256Bytes(content).joinToString("") { "%02x".format(it) }
    }

    fun matches(raw: String, expectedRaw: String): Boolean {
        return MessageDigest.isEqual(sha256Bytes(raw), sha256Bytes(expectedRaw))
    }

    private fun sha256Bytes(content: String): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        return digest.digest(content.toByteArray())
    }
}
