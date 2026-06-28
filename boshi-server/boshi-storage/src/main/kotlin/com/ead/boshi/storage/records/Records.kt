package com.ead.boshi.storage.records

import io.github.darkryh.katalyst.repositories.Identifiable

data class EmailMessageRecord(
    override val id: Long? = null,
    val messageId: String,
    val senderEmail: String,
    val subject: String,
    val htmlBody: String,
    val textBody: String? = null,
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
    val messageId: String,
    val recipientEmail: String,
    val status: String,
    val nextAttemptAtMillis: Long? = null,
    val attemptCount: Int,
    val lastErrorKind: String? = null,
    val lastErrorMessage: String? = null,
    val deliveredAtMillis: Long? = null,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
) : Identifiable<Long>

data class DeliveryAttemptRecord(
    override val id: Long? = null,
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
