package com.ead.boshi.application.usecases

import com.ead.boshi.application.ports.Clock
import com.ead.boshi.application.ports.SenderIdentityRepository
import com.ead.boshi.domain.EmailAddress
import com.ead.boshi.domain.SenderIdentity
import com.ead.boshi.domain.SenderIdentityStatus
import io.github.darkryh.katalyst.core.component.Service

data class CreateSenderIdentityCommand(
    val projectId: String,
    val email: String? = null,
    val domain: String,
    val displayName: String? = null
)

data class SenderIdentityResult(
    val email: String?,
    val domain: String,
    val status: String
)

class CreateSenderIdentityUseCase(
    private val senderIdentityRepository: SenderIdentityRepository,
    private val clock: Clock
) : Service {
    suspend fun execute(command: CreateSenderIdentityCommand): SenderIdentityResult = transactionManager.transaction {
        val email = command.email?.let(EmailAddress::parse)
        val domain = validateSenderIdentityInput(command.projectId, command.domain, email)
        val now = clock.nowMillis()
        val saved = senderIdentityRepository.save(
            SenderIdentity(
                projectId = command.projectId,
                email = email,
                domain = domain,
                displayName = command.displayName,
                status = SenderIdentityStatus.Pending,
                createdAtMillis = now,
                updatedAtMillis = now
            )
        )
        SenderIdentityResult(
            email = saved.email?.value,
            domain = saved.domain,
            status = saved.status.name
        )
    }
}

data class ActivateSenderIdentityCommand(
    val projectId: String,
    val email: String? = null,
    val domain: String,
    val displayName: String? = null
)

class ActivateSenderIdentityUseCase(
    private val senderIdentityRepository: SenderIdentityRepository,
    private val clock: Clock
) : Service {
    suspend fun execute(command: ActivateSenderIdentityCommand): SenderIdentityResult = transactionManager.transaction {
        val email = command.email?.let(EmailAddress::parse)
        val domain = validateSenderIdentityInput(command.projectId, command.domain, email)
        val now = clock.nowMillis()
        val existing = senderIdentityRepository.findByProjectAndIdentity(command.projectId, domain, email?.value)
        val identity = existing?.copy(
            displayName = command.displayName ?: existing.displayName,
            status = SenderIdentityStatus.Active,
            updatedAtMillis = now
        ) ?: SenderIdentity(
            projectId = command.projectId,
            email = email,
            domain = domain,
            displayName = command.displayName,
            status = SenderIdentityStatus.Active,
            createdAtMillis = now,
            updatedAtMillis = now
        )
        val saved = senderIdentityRepository.save(identity)
        SenderIdentityResult(
            email = saved.email?.value,
            domain = saved.domain,
            status = saved.status.name
        )
    }
}

private fun validateSenderIdentityInput(projectId: String, rawDomain: String, email: EmailAddress?): String {
    require(projectId.isNotBlank()) { "Project ID is required" }
    val domain = rawDomain.lowercase()
    if (email != null) {
        require(email.domain.equals(domain, ignoreCase = true)) {
            "Sender identity email must belong to the identity domain"
        }
    }
    return domain
}
