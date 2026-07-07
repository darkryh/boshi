package com.ead.boshi.domain

data class EmailMessage(
    val id: Long? = null,
    val projectId: String = "default",
    val messageId: MessageId,
    val sender: EmailAddress,
    val content: EmailContent,
    val contentHash: String,
    val submittedAtMillis: Long,
    val expiresAtMillis: Long,
    val sourceIp: String,
    val senderName: String? = content.fromName,
    val envelopeFrom: EmailAddress = sender,
    val bounceAddress: EmailAddress? = null,
    val idempotencyKey: String? = null,
    val idempotencyHash: String? = null,
    val priority: MessagePriority = MessagePriority.Normal,
    val scheduledAtMillis: Long? = null,
    val templateKey: String? = null,
    val templateVersion: Int? = null,
    val tagsJson: String? = null,
    val metadataJson: String? = null
) {
    init {
        require(projectId.isNotBlank()) { "Project ID cannot be blank" }
    }
}

data class EmailRecipient(
    val id: Long? = null,
    val projectId: String = "default",
    val recipientId: String? = null,
    val messageId: MessageId,
    val recipient: EmailAddress,
    val recipientName: String? = null,
    val kind: RecipientKind = RecipientKind.To,
    val status: DeliveryStatus,
    val nextAttemptAtMillis: Long?,
    val leaseOwner: String? = null,
    val leaseExpiresAtMillis: Long? = null,
    val attemptCount: Int,
    val lastSmtpReplyCode: Int? = null,
    val lastSmtpReplyText: String? = null,
    val lastEnhancedStatusCode: String? = null,
    val lastErrorKind: DeliveryFailureKind? = null,
    val lastErrorMessage: String? = null,
    val deliveredAtMillis: Long? = null,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
) {
    init {
        require(projectId.isNotBlank()) { "Project ID cannot be blank" }
    }
}

data class DeliveryAttempt(
    val id: Long? = null,
    val attemptId: String? = null,
    val projectId: String = "default",
    val messageId: MessageId,
    val recipientId: Long,
    val attemptNumber: Int,
    val transportMode: DeliveryMode,
    val mxHost: String? = null,
    val mxPriority: Int? = null,
    val mxIp: String? = null,
    val port: Int? = null,
    val tlsMode: String? = null,
    val startedAtMillis: Long,
    val finishedAtMillis: Long,
    val smtpReplyCode: Int? = null,
    val smtpReplyText: String? = null,
    val enhancedStatusCode: String? = null,
    val failureKind: DeliveryFailureKind? = null,
    val resultStatus: DeliveryStatus
) {
    init {
        require(projectId.isNotBlank()) { "Project ID cannot be blank" }
    }
}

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

data class SuppressionEntry(
    val id: Long? = null,
    val projectId: String = "default",
    val email: EmailAddress,
    val reason: SuppressionReason,
    val source: String,
    val createdAtMillis: Long,
    val expiresAtMillis: Long? = null
) {
    init {
        require(projectId.isNotBlank()) { "Project ID cannot be blank" }
    }

    fun isActive(nowMillis: Long): Boolean = expiresAtMillis == null || expiresAtMillis > nowMillis
}

data class DomainDeliveryState(
    val id: Long? = null,
    val projectId: String = "default",
    val domain: String,
    val status: DomainDeliveryStatus = DomainDeliveryStatus.Active,
    val consecutiveTemporaryFailures: Int = 0,
    val consecutivePermanentFailures: Int = 0,
    val lastSuccessAtMillis: Long? = null,
    val lastFailureAtMillis: Long? = null,
    val pausedUntilMillis: Long? = null,
    val updatedAtMillis: Long
) {
    init {
        require(projectId.isNotBlank()) { "Project ID cannot be blank" }
    }

    fun isPaused(nowMillis: Long): Boolean =
        status == DomainDeliveryStatus.Paused && pausedUntilMillis != null && pausedUntilMillis > nowMillis
}

enum class DeliveryMode {
    DirectMx
}

enum class RecipientKind {
    To,
    Cc,
    Bcc
}

enum class MessagePriority {
    Low,
    Normal,
    High
}

enum class SuppressionReason {
    Bounce,
    Complaint,
    Manual,
    Policy
}

enum class DomainDeliveryStatus {
    Active,
    Paused
}
