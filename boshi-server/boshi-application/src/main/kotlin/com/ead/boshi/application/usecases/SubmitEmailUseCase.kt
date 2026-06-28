package com.ead.boshi.application.usecases

import com.ead.boshi.application.config.DeliveryConfig
import com.ead.boshi.application.ports.Clock
import com.ead.boshi.application.ports.EmailMessageRepository
import com.ead.boshi.application.ports.EmailRecipientRepository
import com.ead.boshi.application.ports.IdGenerator
import com.ead.boshi.domain.DeliveryStatus
import com.ead.boshi.domain.EmailAddress
import com.ead.boshi.domain.EmailContent
import com.ead.boshi.domain.EmailMessage
import com.ead.boshi.domain.EmailRecipient
import io.github.darkryh.katalyst.core.component.Service
import java.security.MessageDigest

class SubmitEmailUseCase(
    private val deliveryConfig: DeliveryConfig,
    private val messageRepository: EmailMessageRepository,
    private val recipientRepository: EmailRecipientRepository,
    private val idGenerator: IdGenerator,
    private val clock: Clock
) : Service {
    suspend fun execute(command: SubmitEmailCommand): SubmitEmailResult = transactionManager.transaction {
        require(command.to.isNotEmpty()) { "At least one recipient is required" }

        val sender = EmailAddress.parse(command.from)
        val recipients = command.to.distinct().map(EmailAddress::parse)
        val content = EmailContent(command.subject, command.html, command.text)
        val now = clock.nowMillis()
        val messageId = idGenerator.nextMessageId()
        val contentHash = sha256(command.subject + command.html + command.text.orEmpty())

        val message = messageRepository.save(
            EmailMessage(
                messageId = messageId,
                sender = sender,
                content = content,
                contentHash = contentHash,
                submittedAtMillis = now,
                expiresAtMillis = now + deliveryConfig.retentionPolicy.messageBodyDays.daysToMillis(),
                sourceIp = command.sourceIp,
                tagsJson = command.tagsJson,
                metadataJson = command.metadataJson
            )
        )

        recipientRepository.saveAll(
            recipients.map {
                EmailRecipient(
                    messageId = message.messageId,
                    recipient = it,
                    status = DeliveryStatus.Queued,
                    nextAttemptAtMillis = now,
                    attemptCount = 0,
                    createdAtMillis = now,
                    updatedAtMillis = now
                )
            }
        )

        SubmitEmailResult(
            messageId = message.messageId.value,
            status = DeliveryStatus.Queued.name,
            recipients = recipients.size
        )
    }

    private fun sha256(content: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        return digest.digest(content.toByteArray()).joinToString("") { "%02x".format(it) }
    }

    private fun Int.daysToMillis(): Long = this.toLong() * 24L * 60L * 60L * 1000L
}
