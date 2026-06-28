package com.ead.boshi.storage.tables

import com.ead.boshi.storage.records.EmailRecipientRecord
import io.github.darkryh.katalyst.core.persistence.Table
import io.github.darkryh.katalyst.core.persistence.mapping
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable

object EmailRecipientsTable : LongIdTable("email_recipients"), Table<Long, EmailRecipientRecord> {
    val messageId = varchar("message_id", 255).index()
    val recipientEmail = varchar("recipient_email", 255).index()
    val status = varchar("status", 64).index()
    val nextAttemptAtMillis = long("next_attempt_at_millis").nullable().index()
    val attemptCount = integer("attempt_count")
    val lastErrorKind = varchar("last_error_kind", 64).nullable()
    val lastErrorMessage = text("last_error_message").nullable()
    val deliveredAtMillis = long("delivered_at_millis").nullable()
    val createdAtMillis = long("created_at_millis")
    val updatedAtMillis = long("updated_at_millis").index()

    init {
        index(false, messageId, recipientEmail)
        index(false, status, nextAttemptAtMillis)
    }

    override val mapping = mapping<Long, EmailRecipientRecord> {
        generatedId(id, EmailRecipientRecord::id)
        field(messageId, EmailRecipientRecord::messageId)
        field(recipientEmail, EmailRecipientRecord::recipientEmail)
        field(status, EmailRecipientRecord::status)
        field(nextAttemptAtMillis, EmailRecipientRecord::nextAttemptAtMillis)
        field(attemptCount, EmailRecipientRecord::attemptCount)
        field(lastErrorKind, EmailRecipientRecord::lastErrorKind)
        field(lastErrorMessage, EmailRecipientRecord::lastErrorMessage)
        field(deliveredAtMillis, EmailRecipientRecord::deliveredAtMillis)
        field(createdAtMillis, EmailRecipientRecord::createdAtMillis)
        field(updatedAtMillis, EmailRecipientRecord::updatedAtMillis)

        construct {
            EmailRecipientRecord(
                id = this[id],
                messageId = this[messageId],
                recipientEmail = this[recipientEmail],
                status = this[status],
                nextAttemptAtMillis = this[nextAttemptAtMillis],
                attemptCount = this[attemptCount],
                lastErrorKind = this[lastErrorKind],
                lastErrorMessage = this[lastErrorMessage],
                deliveredAtMillis = this[deliveredAtMillis],
                createdAtMillis = this[createdAtMillis],
                updatedAtMillis = this[updatedAtMillis]
            )
        }
    }
}
