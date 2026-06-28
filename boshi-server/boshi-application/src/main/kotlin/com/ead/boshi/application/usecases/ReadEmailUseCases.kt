package com.ead.boshi.application.usecases

import com.ead.boshi.application.ports.EmailMessageRepository
import com.ead.boshi.application.ports.EmailRecipientRepository
import com.ead.boshi.domain.DeliveryStatus
import com.ead.boshi.domain.MessageId
import com.ead.boshi.domain.MessageIdRequiredException
import com.ead.boshi.domain.MessageNotFoundException
import io.github.darkryh.katalyst.core.component.Service

class GetEmailStatusUseCase(
    private val messageRepository: EmailMessageRepository,
    private val recipientRepository: EmailRecipientRepository
) : Service {
    suspend fun execute(rawMessageId: String?): EmailStatusResult = transactionManager.transaction {
        if (rawMessageId.isNullOrBlank()) throw MessageIdRequiredException()
        val messageId = MessageId(rawMessageId)
        messageRepository.findByMessageId(messageId) ?: throw MessageNotFoundException(rawMessageId)
        val recipients = recipientRepository.findByMessageId(messageId)

        EmailStatusResult(
            messageId = messageId.value,
            status = aggregateStatus(recipients.map { it.status }).name,
            recipients = recipients.map {
                RecipientStatusResult(
                    recipient = it.recipient.value,
                    status = it.status.name,
                    attempts = it.attemptCount,
                    nextAttemptAtMillis = it.nextAttemptAtMillis,
                    lastErrorKind = it.lastErrorKind?.name,
                    lastErrorMessage = it.lastErrorMessage,
                    deliveredAtMillis = it.deliveredAtMillis
                )
            }
        )
    }
}

class ListEmailsUseCase(
    private val messageRepository: EmailMessageRepository,
    private val recipientRepository: EmailRecipientRepository
) : Service {
    suspend fun execute(page: Int, limit: Int): List<EmailSummaryResult> = transactionManager.transaction {
        val safePage = page.coerceAtLeast(1)
        val safeLimit = limit.coerceIn(1, 100)
        val messages = messageRepository.findAll(safePage, safeLimit)
        val recipientsByMessage = recipientRepository
            .findByMessageIds(messages.map { it.messageId })
            .groupBy { it.messageId }

        messages.map { message ->
            val recipients = recipientsByMessage[message.messageId].orEmpty()
            EmailSummaryResult(
                messageId = message.messageId.value,
                sender = message.sender.value,
                subject = message.content.subject,
                submittedAtMillis = message.submittedAtMillis,
                status = aggregateStatus(recipients.map { it.status }).name,
                recipients = recipients.map { it.recipient.value },
                tagsJson = message.tagsJson
            )
        }
    }
}

class GetEmailStatsUseCase(
    private val messageRepository: EmailMessageRepository,
    private val recipientRepository: EmailRecipientRepository
) : Service {
    suspend fun execute(): EmailStatsResult = transactionManager.transaction {
        EmailStatsResult(
            totalMessages = messageRepository.countMessages(),
            queuedRecipients = recipientRepository.countByStatus(DeliveryStatus.Queued),
            deliveringRecipients = recipientRepository.countByStatus(DeliveryStatus.Delivering),
            deliveredRecipients = recipientRepository.countByStatus(DeliveryStatus.Delivered),
            temporaryFailedRecipients = recipientRepository.countByStatus(DeliveryStatus.TemporarilyFailed),
            permanentFailedRecipients = recipientRepository.countByStatus(DeliveryStatus.PermanentlyFailed)
        )
    }
}

internal fun aggregateStatus(statuses: List<DeliveryStatus>): DeliveryStatus = when {
    statuses.isEmpty() -> DeliveryStatus.Queued
    statuses.all { it == DeliveryStatus.Delivered } -> DeliveryStatus.Delivered
    statuses.any { it == DeliveryStatus.Delivering } -> DeliveryStatus.Delivering
    statuses.any { it == DeliveryStatus.Queued } -> DeliveryStatus.Queued
    statuses.any { it == DeliveryStatus.TemporarilyFailed } -> DeliveryStatus.TemporarilyFailed
    statuses.all { it == DeliveryStatus.PermanentlyFailed } -> DeliveryStatus.PermanentlyFailed
    else -> DeliveryStatus.TemporarilyFailed
}
