package com.ead.boshi.application.usecases

import com.ead.boshi.application.config.BootstrapConfig
import com.ead.boshi.application.ports.Clock
import com.ead.boshi.application.ports.ProjectApiKeyRepository
import com.ead.boshi.application.ports.ProjectRepository
import com.ead.boshi.application.ports.SenderIdentityRepository
import com.ead.boshi.domain.Project
import com.ead.boshi.domain.ProjectApiKey
import com.ead.boshi.domain.SenderIdentity
import com.ead.boshi.domain.SenderIdentityStatus
import io.github.darkryh.katalyst.core.component.Service
import io.github.darkryh.katalyst.di.lifecycle.ReadyHook
import org.slf4j.LoggerFactory

class BootstrapProjectReadyHook(
    private val config: BootstrapConfig,
    private val projectRepository: ProjectRepository,
    private val apiKeyRepository: ProjectApiKeyRepository,
    private val senderIdentityRepository: SenderIdentityRepository,
    private val clock: Clock
) : Service, ReadyHook {
    private val logger = LoggerFactory.getLogger(this::class.java)

    override suspend fun onReady() {
        transactionManager.transaction {
            val now = clock.nowMillis()
            val project = projectRepository.findByProjectId(config.projectId)
                ?: projectRepository.save(
                    Project(
                        projectId = config.projectId,
                        projectKey = config.projectKey,
                        name = config.projectName,
                        createdAtMillis = now,
                        updatedAtMillis = now
                    )
                ).also {
                    logger.info("Bootstrapped Boshi project {}", it.projectKey)
                }

            if (apiKeyRepository.countActive() == 0L && config.apiKey.isNotBlank()) {
                apiKeyRepository.save(
                    ProjectApiKey(
                        projectId = project.projectId,
                        keyPrefix = config.apiKey.take(12),
                        keyHash = ApiKeyHasher.sha256(config.apiKey),
                        name = "Bootstrap API key",
                        createdAtMillis = now
                    )
                )
                logger.info("Bootstrapped Boshi API key for project {}", project.projectKey)
            }

            if (senderIdentityRepository.findActiveByProject(project.projectId).isEmpty() &&
                config.senderDomain.isNotBlank()
            ) {
                senderIdentityRepository.save(
                    SenderIdentity(
                        projectId = project.projectId,
                        domain = config.senderDomain.lowercase(),
                        status = SenderIdentityStatus.Active,
                        createdAtMillis = now,
                        updatedAtMillis = now
                    )
                )
                logger.info("Bootstrapped sender domain {} for project {}", config.senderDomain, project.projectKey)
            }
        }
    }
}
