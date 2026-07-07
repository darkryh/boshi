package com.ead.boshi.storage.tables

import com.ead.boshi.storage.records.EmailRecipientRecord
import io.github.darkryh.katalyst.core.persistence.Table
import io.github.darkryh.katalyst.core.persistence.mapping
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable

object EmailRecipientsTable : LongIdTable(DatabaseSchemas.mailTable("email_recipients")), Table<Long, EmailRecipientRecord> {
    val projectId = varchar("project_id", 128).index()
    val recipientId = varchar("recipient_id", 255).nullable()
    val messageId = varchar("message_id", 255).index()
    val recipientEmail = varchar("recipient_email", 255).index()
    val recipientName = varchar("recipient_name", 255).nullable()
    val recipientKind = varchar("recipient_kind", 32)
    val status = varchar("status", 64).index()
    val nextAttemptAtMillis = long("next_attempt_at_millis").nullable().index()
    val leaseOwner = varchar("lease_owner", 255).nullable()
    val leaseExpiresAtMillis = long("lease_expires_at_millis").nullable().index()
    val attemptCount = integer("attempt_count")
    val lastSmtpReplyCode = integer("last_smtp_reply_code").nullable()
    val lastSmtpReplyText = text("last_smtp_reply_text").nullable()
    val lastEnhancedStatusCode = varchar("last_enhanced_status_code", 32).nullable()
    val lastErrorKind = varchar("last_error_kind", 64).nullable()
    val lastErrorMessage = text("last_error_message").nullable()
    val deliveredAtMillis = long("delivered_at_millis").nullable()
    val createdAtMillis = long("created_at_millis")
    val updatedAtMillis = long("updated_at_millis").index()

    init {
        uniqueIndex(projectId, recipientId)
        index(false, projectId, messageId)
        index(false, projectId, messageId, recipientEmail)
        index(false, projectId, status, nextAttemptAtMillis)
        index(false, projectId, status, leaseExpiresAtMillis)
        index(false, projectId, recipientEmail)
    }

    override val mapping = mapping<Long, EmailRecipientRecord> {
        generatedId(id, EmailRecipientRecord::id)
        field(projectId, EmailRecipientRecord::projectId)
        field(recipientId, EmailRecipientRecord::recipientId)
        field(messageId, EmailRecipientRecord::messageId)
        field(recipientEmail, EmailRecipientRecord::recipientEmail)
        field(recipientName, EmailRecipientRecord::recipientName)
        field(recipientKind, EmailRecipientRecord::recipientKind)
        field(status, EmailRecipientRecord::status)
        field(nextAttemptAtMillis, EmailRecipientRecord::nextAttemptAtMillis)
        field(leaseOwner, EmailRecipientRecord::leaseOwner)
        field(leaseExpiresAtMillis, EmailRecipientRecord::leaseExpiresAtMillis)
        field(attemptCount, EmailRecipientRecord::attemptCount)
        field(lastSmtpReplyCode, EmailRecipientRecord::lastSmtpReplyCode)
        field(lastSmtpReplyText, EmailRecipientRecord::lastSmtpReplyText)
        field(lastEnhancedStatusCode, EmailRecipientRecord::lastEnhancedStatusCode)
        field(lastErrorKind, EmailRecipientRecord::lastErrorKind)
        field(lastErrorMessage, EmailRecipientRecord::lastErrorMessage)
        field(deliveredAtMillis, EmailRecipientRecord::deliveredAtMillis)
        field(createdAtMillis, EmailRecipientRecord::createdAtMillis)
        field(updatedAtMillis, EmailRecipientRecord::updatedAtMillis)

        construct {
            EmailRecipientRecord(
                id = this[id],
                projectId = this[projectId],
                recipientId = this[recipientId],
                messageId = this[messageId],
                recipientEmail = this[recipientEmail],
                recipientName = this[recipientName],
                recipientKind = this[recipientKind],
                status = this[status],
                nextAttemptAtMillis = this[nextAttemptAtMillis],
                leaseOwner = this[leaseOwner],
                leaseExpiresAtMillis = this[leaseExpiresAtMillis],
                attemptCount = this[attemptCount],
                lastSmtpReplyCode = this[lastSmtpReplyCode],
                lastSmtpReplyText = this[lastSmtpReplyText],
                lastEnhancedStatusCode = this[lastEnhancedStatusCode],
                lastErrorKind = this[lastErrorKind],
                lastErrorMessage = this[lastErrorMessage],
                deliveredAtMillis = this[deliveredAtMillis],
                createdAtMillis = this[createdAtMillis],
                updatedAtMillis = this[updatedAtMillis]
            )
        }
    }
}
