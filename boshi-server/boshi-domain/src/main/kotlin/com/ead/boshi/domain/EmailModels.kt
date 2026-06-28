package com.ead.boshi.domain

data class EmailMessage(
    val id: Long? = null,
    val messageId: MessageId,
    val sender: EmailAddress,
    val content: EmailContent,
    val contentHash: String,
    val submittedAtMillis: Long,
    val expiresAtMillis: Long,
    val sourceIp: String,
    val tagsJson: String? = null,
    val metadataJson: String? = null
)

data class EmailRecipient(
    val id: Long? = null,
    val messageId: MessageId,
    val recipient: EmailAddress,
    val status: DeliveryStatus,
    val nextAttemptAtMillis: Long?,
    val attemptCount: Int,
    val lastErrorKind: DeliveryFailureKind? = null,
    val lastErrorMessage: String? = null,
    val deliveredAtMillis: Long? = null,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
)

data class DeliveryAttempt(
    val id: Long? = null,
    val messageId: MessageId,
    val recipientId: Long,
    val attemptNumber: Int,
    val transportMode: DeliveryMode,
    val mxHost: String? = null,
    val mxPriority: Int? = null,
    val port: Int? = null,
    val startedAtMillis: Long,
    val finishedAtMillis: Long,
    val smtpReplyCode: Int? = null,
    val smtpReplyText: String? = null,
    val failureKind: DeliveryFailureKind? = null,
    val resultStatus: DeliveryStatus
)

data class MxRecord(
    val id: Long? = null,
    val domain: String,
    val host: String,
    val priority: Int,
    val resolvedAtMillis: Long,
    val expiresAtMillis: Long,
    val failedAttempts: Int = 0,
    val lastFailedAtMillis: Long? = null
)

enum class DeliveryMode {
    DirectMx
}
