package com.ead.boshi.application.usecases

import com.ead.boshi.application.config.DeliveryConfig
import com.ead.boshi.application.ports.Clock
import com.ead.boshi.application.ports.DeliverEmailCommand
import com.ead.boshi.application.ports.DeliveryAttemptRepository
import com.ead.boshi.application.ports.DeliveryTransportResult
import com.ead.boshi.application.ports.EmailMessageRepository
import com.ead.boshi.application.ports.EmailRecipientRepository
import com.ead.boshi.application.ports.MailTransport
import com.ead.boshi.domain.DeliveryAttempt
import com.ead.boshi.domain.DeliveryFailureKind
import com.ead.boshi.domain.DeliveryMode
import com.ead.boshi.domain.DeliveryStatus
import com.ead.boshi.domain.EmailRecipient
import io.github.darkryh.katalyst.core.component.Service

class ProcessQueuedDeliveriesUseCase(
    private val deliveryConfig: DeliveryConfig,
    private val messageRepository: EmailMessageRepository,
    private val recipientRepository: EmailRecipientRepository,
    private val attemptRepository: DeliveryAttemptRepository,
    private val mailTransport: MailTransport,
    private val clock: Clock
) : Service {
    suspend fun execute(): ProcessingResult {
        val due = transactionManager.transaction {
            recipientRepository.findQueuedDue(clock.nowMillis(), deliveryConfig.batchSize)
        }
        return processRecipients(due)
    }

    private suspend fun processRecipients(recipients: List<EmailRecipient>): ProcessingResult =
        DeliveryProcessingWorkflow(
            deliveryConfig = deliveryConfig,
            messageRepository = messageRepository,
            recipientRepository = recipientRepository,
            attemptRepository = attemptRepository,
            mailTransport = mailTransport,
            clock = clock,
            transaction = { block -> transactionManager.transaction { block() } }
        ).process(recipients)
}

class RetryFailedDeliveriesUseCase(
    private val deliveryConfig: DeliveryConfig,
    private val messageRepository: EmailMessageRepository,
    private val recipientRepository: EmailRecipientRepository,
    private val attemptRepository: DeliveryAttemptRepository,
    private val mailTransport: MailTransport,
    private val clock: Clock
) : Service {
    suspend fun execute(): ProcessingResult {
        val due = transactionManager.transaction {
            recipientRepository.findRetryDue(clock.nowMillis(), deliveryConfig.batchSize)
        }
        return DeliveryProcessingWorkflow(
            deliveryConfig = deliveryConfig,
            messageRepository = messageRepository,
            recipientRepository = recipientRepository,
            attemptRepository = attemptRepository,
            mailTransport = mailTransport,
            clock = clock,
            transaction = { block -> transactionManager.transaction { block() } }
        ).process(due)
    }
}

private class DeliveryProcessingWorkflow(
    private val deliveryConfig: DeliveryConfig,
    private val messageRepository: EmailMessageRepository,
    private val recipientRepository: EmailRecipientRepository,
    private val attemptRepository: DeliveryAttemptRepository,
    private val mailTransport: MailTransport,
    private val clock: Clock,
    private val transaction: suspend (() -> Unit) -> Unit
) {
    suspend fun process(recipients: List<EmailRecipient>): ProcessingResult {
        var delivered = 0L
        var temporaryFailed = 0L
        var permanentFailed = 0L

        recipients.forEach { recipient ->
            val recipientId = requireNotNull(recipient.id) {
                "Queued recipient ${recipient.recipient.value} for ${recipient.messageId.value} must have a persisted ID"
            }

            var message: com.ead.boshi.domain.EmailMessage? = null
            transaction {
                message = messageRepository.findByMessageId(recipient.messageId)
            }

            val attemptNumber = recipient.attemptCount + 1
            val started = clock.nowMillis()
            val result = if (message == null) {
                DeliveryTransportResult(
                    mode = DeliveryMode.DirectMx,
                    success = false,
                    failureKind = DeliveryFailureKind.PolicyRejected,
                    errorMessage = "Message ${recipient.messageId.value} not found for recipient $recipientId"
                )
            } else {
                mailTransport.deliver(DeliverEmailCommand(message!!, recipient, attemptNumber))
            }
            val finished = clock.nowMillis()
            val updated = applyResult(recipient, result, attemptNumber, finished)

            transaction {
                recipientRepository.save(updated)
                attemptRepository.save(
                    DeliveryAttempt(
                        messageId = recipient.messageId,
                        recipientId = recipientId,
                        attemptNumber = attemptNumber,
                        transportMode = result.mode,
                        mxHost = result.mxHost,
                        mxPriority = result.mxPriority,
                        port = result.port,
                        startedAtMillis = started,
                        finishedAtMillis = finished,
                        smtpReplyCode = result.smtpReply?.code,
                        smtpReplyText = result.smtpReply?.text,
                        failureKind = result.failureKind,
                        resultStatus = updated.status
                    )
                )
            }

            when (updated.status) {
                DeliveryStatus.Delivered -> delivered++
                DeliveryStatus.TemporarilyFailed -> temporaryFailed++
                DeliveryStatus.PermanentlyFailed -> permanentFailed++
                else -> Unit
            }
        }

        return ProcessingResult(
            processed = recipients.size.toLong(),
            delivered = delivered,
            temporaryFailed = temporaryFailed,
            permanentFailed = permanentFailed
        )
    }

    private fun applyResult(
        recipient: EmailRecipient,
        result: DeliveryTransportResult,
        attemptNumber: Int,
        now: Long
    ): EmailRecipient {
        if (result.success) {
            return recipient.copy(
                status = DeliveryStatus.Delivered,
                attemptCount = attemptNumber,
                nextAttemptAtMillis = null,
                lastErrorKind = null,
                lastErrorMessage = null,
                deliveredAtMillis = now,
                updatedAtMillis = now
            )
        }

        val failureKind = result.failureKind ?: DeliveryFailureKind.Unknown
        val shouldRetry = deliveryConfig.retryPolicy.shouldRetry(attemptNumber, failureKind)
        return if (shouldRetry) {
            recipient.copy(
                status = DeliveryStatus.TemporarilyFailed,
                attemptCount = attemptNumber,
                nextAttemptAtMillis = now + deliveryConfig.retryPolicy.delayMillis(attemptNumber),
                lastErrorKind = failureKind,
                lastErrorMessage = result.errorMessage ?: result.smtpReply?.text,
                updatedAtMillis = now
            )
        } else {
            recipient.copy(
                status = DeliveryStatus.PermanentlyFailed,
                attemptCount = attemptNumber,
                nextAttemptAtMillis = null,
                lastErrorKind = failureKind,
                lastErrorMessage = result.errorMessage ?: result.smtpReply?.text,
                updatedAtMillis = now
            )
        }
    }
}
