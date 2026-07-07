package com.ead.boshi.application.usecases

import com.ead.boshi.application.config.DeliveryConfig
import com.ead.boshi.application.ports.Clock
import com.ead.boshi.application.ports.DeliverEmailCommand
import com.ead.boshi.application.ports.DeliveryAttemptRepository
import com.ead.boshi.application.ports.DeliveryTransportResult
import com.ead.boshi.application.ports.DomainDeliveryStateRepository
import com.ead.boshi.application.ports.EmailMessageRepository
import com.ead.boshi.application.ports.EmailRecipientRepository
import com.ead.boshi.application.ports.MailTransport
import com.ead.boshi.application.ports.SuppressionRepository
import com.ead.boshi.domain.DeliveryAttempt
import com.ead.boshi.domain.DeliveryFailureKind
import com.ead.boshi.domain.DeliveryMode
import com.ead.boshi.domain.DeliveryStatus
import com.ead.boshi.domain.DomainDeliveryState
import com.ead.boshi.domain.DomainDeliveryStatus
import com.ead.boshi.domain.EmailRecipient
import io.github.darkryh.katalyst.core.component.Service
import java.util.UUID

class ProcessQueuedDeliveriesUseCase(
    private val deliveryConfig: DeliveryConfig,
    private val messageRepository: EmailMessageRepository,
    private val recipientRepository: EmailRecipientRepository,
    private val suppressionRepository: SuppressionRepository,
    private val domainDeliveryStateRepository: DomainDeliveryStateRepository,
    private val attemptRepository: DeliveryAttemptRepository,
    private val mailTransport: MailTransport,
    private val clock: Clock
) : Service {
    suspend fun execute(): ProcessingResult {
        val due = transactionManager.transaction {
            val now = clock.nowMillis()
            recipientRepository.releaseExpiredLeases(now)
            recipientRepository.claimQueuedDue(
                nowMillis = now,
                limit = deliveryConfig.batchSize,
                owner = "boshi-${UUID.randomUUID()}",
                leaseMillis = deliveryConfig.leaseSeconds * 1000L
            )
        }
        return processRecipients(due)
    }

    private suspend fun processRecipients(recipients: List<EmailRecipient>): ProcessingResult =
        DeliveryProcessingWorkflow(
            deliveryConfig = deliveryConfig,
            messageRepository = messageRepository,
            recipientRepository = recipientRepository,
            suppressionRepository = suppressionRepository,
            domainDeliveryStateRepository = domainDeliveryStateRepository,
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
    private val suppressionRepository: SuppressionRepository,
    private val domainDeliveryStateRepository: DomainDeliveryStateRepository,
    private val attemptRepository: DeliveryAttemptRepository,
    private val mailTransport: MailTransport,
    private val clock: Clock
) : Service {
    suspend fun execute(): ProcessingResult {
        val due = transactionManager.transaction {
            val now = clock.nowMillis()
            recipientRepository.releaseExpiredLeases(now)
            recipientRepository.claimRetryDue(
                nowMillis = now,
                limit = deliveryConfig.batchSize,
                owner = "boshi-${UUID.randomUUID()}",
                leaseMillis = deliveryConfig.leaseSeconds * 1000L
            )
        }
        return DeliveryProcessingWorkflow(
            deliveryConfig = deliveryConfig,
            messageRepository = messageRepository,
            recipientRepository = recipientRepository,
            suppressionRepository = suppressionRepository,
            domainDeliveryStateRepository = domainDeliveryStateRepository,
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
    private val suppressionRepository: SuppressionRepository,
    private val domainDeliveryStateRepository: DomainDeliveryStateRepository,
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
                message = messageRepository.findByProjectAndMessageId(recipient.projectId, recipient.messageId)
            }

            val attemptNumber = recipient.attemptCount + 1
            val started = clock.nowMillis()
            var gate: DeliveryGate? = null
            val result = if (message == null) {
                DeliveryTransportResult(
                    mode = DeliveryMode.DirectMx,
                    success = false,
                    failureKind = DeliveryFailureKind.PolicyRejected,
                    errorMessage = "Message ${recipient.messageId.value} not found for recipient $recipientId"
                )
            } else {
                transaction {
                    gate = deliveryGate(recipient, started)
                }
                gate?.result ?: mailTransport.deliver(DeliverEmailCommand(message!!, recipient, attemptNumber))
            }
            val finished = clock.nowMillis()
            val updated = applyResult(
                recipient = recipient,
                result = result,
                attemptNumber = attemptNumber,
                now = finished,
                nextAttemptAtMillisOverride = gate?.nextAttemptAtMillis
            )

            transaction {
                if (message != null && gate?.updateDomainState != false) {
                    updateDomainState(recipient.projectId, recipient.recipient.domain, result, finished)
                }
                recipientRepository.save(updated)
                attemptRepository.save(
                        DeliveryAttempt(
                            projectId = recipient.projectId,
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

    private fun deliveryGate(recipient: EmailRecipient, now: Long): DeliveryGate? {
        val suppression = suppressionRepository.findActiveByProjectAndEmail(recipient.projectId, recipient.recipient, now)
        if (suppression != null) {
            return DeliveryGate(
                result = DeliveryTransportResult(
                    mode = DeliveryMode.DirectMx,
                    success = false,
                    failureKind = DeliveryFailureKind.Suppressed,
                    errorMessage = "Recipient suppressed: ${suppression.reason}"
                ),
                updateDomainState = false
            )
        }

        val domainState = domainDeliveryStateRepository.findByProjectAndDomain(recipient.projectId, recipient.recipient.domain)
        if (domainState?.isPaused(now) == true) {
            return DeliveryGate(
                result = DeliveryTransportResult(
                    mode = DeliveryMode.DirectMx,
                    success = false,
                    failureKind = DeliveryFailureKind.DomainThrottled,
                    errorMessage = "Domain ${recipient.recipient.domain} paused until ${domainState.pausedUntilMillis}"
                ),
                nextAttemptAtMillis = domainState.pausedUntilMillis,
                updateDomainState = false
            )
        }

        return null
    }

    private fun updateDomainState(projectId: String, domain: String, result: DeliveryTransportResult, now: Long) {
        val current = domainDeliveryStateRepository.findByProjectAndDomain(projectId, domain)
            ?: DomainDeliveryState(projectId = projectId, domain = domain, updatedAtMillis = now)
        val updated = if (result.success) {
            current.copy(
                status = DomainDeliveryStatus.Active,
                consecutiveTemporaryFailures = 0,
                consecutivePermanentFailures = 0,
                lastSuccessAtMillis = now,
                pausedUntilMillis = null,
                updatedAtMillis = now
            )
        } else {
            val failureKind = result.failureKind ?: DeliveryFailureKind.Unknown
            if (failureKind.isDomainTemporaryFailure()) {
                val failures = current.consecutiveTemporaryFailures + 1
                val pausedUntil = if (failures >= deliveryConfig.perDomainTemporaryFailureThreshold) {
                    now + deliveryConfig.perDomainTemporaryFailurePauseSeconds * 1000L
                } else {
                    null
                }
                current.copy(
                    status = if (pausedUntil == null) DomainDeliveryStatus.Active else DomainDeliveryStatus.Paused,
                    consecutiveTemporaryFailures = failures,
                    consecutivePermanentFailures = 0,
                    lastFailureAtMillis = now,
                    pausedUntilMillis = pausedUntil,
                    updatedAtMillis = now
                )
            } else {
                current.copy(
                    consecutivePermanentFailures = current.consecutivePermanentFailures + 1,
                    lastFailureAtMillis = now,
                    updatedAtMillis = now
                )
            }
        }
        domainDeliveryStateRepository.save(updated)
    }

    private fun applyResult(
        recipient: EmailRecipient,
        result: DeliveryTransportResult,
        attemptNumber: Int,
        now: Long,
        nextAttemptAtMillisOverride: Long? = null
    ): EmailRecipient {
        if (result.success) {
            return recipient.copy(
                status = DeliveryStatus.Delivered,
                attemptCount = attemptNumber,
                nextAttemptAtMillis = null,
                leaseOwner = null,
                leaseExpiresAtMillis = null,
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
                nextAttemptAtMillis = nextAttemptAtMillisOverride
                    ?: (now + deliveryConfig.retryPolicy.delayMillis(attemptNumber)),
                leaseOwner = null,
                leaseExpiresAtMillis = null,
                lastErrorKind = failureKind,
                lastErrorMessage = result.errorMessage ?: result.smtpReply?.text,
                updatedAtMillis = now
            )
        } else {
            recipient.copy(
                status = DeliveryStatus.PermanentlyFailed,
                attemptCount = attemptNumber,
                nextAttemptAtMillis = null,
                leaseOwner = null,
                leaseExpiresAtMillis = null,
                lastErrorKind = failureKind,
                lastErrorMessage = result.errorMessage ?: result.smtpReply?.text,
                updatedAtMillis = now
            )
        }
    }
}

private data class DeliveryGate(
    val result: DeliveryTransportResult,
    val nextAttemptAtMillis: Long? = null,
    val updateDomainState: Boolean = true
)

private fun DeliveryFailureKind.isDomainTemporaryFailure(): Boolean = when (this) {
    DeliveryFailureKind.DnsFailure,
    DeliveryFailureKind.ConnectionFailure,
    DeliveryFailureKind.Timeout,
    DeliveryFailureKind.TemporarySmtpFailure,
    DeliveryFailureKind.Unknown -> true
    else -> false
}
