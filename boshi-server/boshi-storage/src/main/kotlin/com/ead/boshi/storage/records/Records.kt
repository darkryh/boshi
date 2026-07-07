package com.ead.boshi.storage.records

import io.github.darkryh.katalyst.repositories.Identifiable

data class ProjectRecord(
    override val id: Long? = null,
    val projectId: String,
    val projectKey: String,
    val name: String,
    val status: String,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
) : Identifiable<Long>

data class ProjectApiKeyRecord(
    override val id: Long? = null,
    val projectId: String,
    val keyPrefix: String,
    val keyHash: String,
    val name: String,
    val status: String,
    val createdAtMillis: Long,
    val lastUsedAtMillis: Long? = null,
    val revokedAtMillis: Long? = null
) : Identifiable<Long>

data class SenderIdentityRecord(
    override val id: Long? = null,
    val projectId: String,
    val email: String? = null,
    val domain: String,
    val displayName: String? = null,
    val status: String,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
) : Identifiable<Long>

data class EmailTemplateRecord(
    override val id: Long? = null,
    val projectId: String,
    val templateKey: String,
    val name: String,
    val description: String? = null,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
) : Identifiable<Long>

data class EmailTemplateVersionRecord(
    override val id: Long? = null,
    val projectId: String,
    val templateId: Long,
    val templateKey: String,
    val version: Int,
    val status: String,
    val subjectTemplate: String,
    val htmlTemplate: String? = null,
    val textTemplate: String? = null,
    val requiredVariablesJson: String? = null,
    val createdAtMillis: Long,
    val activatedAtMillis: Long? = null
) : Identifiable<Long>

data class EmailMessageRecord(
    override val id: Long? = null,
    val projectId: String,
    val messageId: String,
    val senderEmail: String,
    val senderName: String? = null,
    val envelopeFrom: String,
    val bounceAddress: String? = null,
    val idempotencyKey: String? = null,
    val idempotencyHash: String? = null,
    val priority: String,
    val scheduledAtMillis: Long? = null,
    val templateKey: String? = null,
    val templateVersion: Int? = null,
    val subject: String,
    val htmlBody: String,
    val textBody: String? = null,
    val replyToJson: String? = null,
    val customHeadersJson: String? = null,
    val attachmentsJson: String? = null,
    val contentHash: String,
    val contentSizeBytes: Long,
    val submittedAtMillis: Long,
    val expiresAtMillis: Long,
    val sourceIp: String,
    val tagsJson: String? = null,
    val metadataJson: String? = null
) : Identifiable<Long>

data class EmailRecipientRecord(
    override val id: Long? = null,
    val projectId: String,
    val recipientId: String? = null,
    val messageId: String,
    val recipientEmail: String,
    val recipientName: String? = null,
    val recipientKind: String,
    val status: String,
    val nextAttemptAtMillis: Long? = null,
    val leaseOwner: String? = null,
    val leaseExpiresAtMillis: Long? = null,
    val attemptCount: Int,
    val lastSmtpReplyCode: Int? = null,
    val lastSmtpReplyText: String? = null,
    val lastEnhancedStatusCode: String? = null,
    val lastErrorKind: String? = null,
    val lastErrorMessage: String? = null,
    val deliveredAtMillis: Long? = null,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
) : Identifiable<Long>

data class DeliveryAttemptRecord(
    override val id: Long? = null,
    val projectId: String,
    val messageId: String,
    val recipientId: Long,
    val attemptNumber: Int,
    val transportMode: String,
    val mxHost: String? = null,
    val mxPriority: Int? = null,
    val port: Int? = null,
    val startedAtMillis: Long,
    val finishedAtMillis: Long,
    val smtpReplyCode: Int? = null,
    val smtpReplyText: String? = null,
    val failureKind: String? = null,
    val resultStatus: String
) : Identifiable<Long>

data class MxRecordRecord(
    override val id: Long? = null,
    val domain: String,
    val host: String,
    val priority: Int,
    val resolvedAtMillis: Long,
    val expiresAtMillis: Long,
    val failedAttempts: Int = 0,
    val lastFailedAtMillis: Long? = null
) : Identifiable<Long>

data class SuppressionEntryRecord(
    override val id: Long? = null,
    val projectId: String,
    val email: String,
    val reason: String,
    val source: String,
    val createdAtMillis: Long,
    val expiresAtMillis: Long? = null
) : Identifiable<Long>

data class DomainDeliveryStateRecord(
    override val id: Long? = null,
    val projectId: String,
    val domain: String,
    val status: String,
    val consecutiveTemporaryFailures: Int,
    val consecutivePermanentFailures: Int,
    val lastSuccessAtMillis: Long? = null,
    val lastFailureAtMillis: Long? = null,
    val pausedUntilMillis: Long? = null,
    val updatedAtMillis: Long
) : Identifiable<Long>
