package com.ead.boshi.storage.tables

import com.ead.boshi.storage.records.EmailMessageRecord
import io.github.darkryh.katalyst.core.persistence.Table
import io.github.darkryh.katalyst.core.persistence.mapping
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable

object EmailMessagesTable : LongIdTable("email_messages"), Table<Long, EmailMessageRecord> {
    val messageId = varchar("message_id", 255).uniqueIndex()
    val senderEmail = varchar("sender_email", 255).index()
    val subject = varchar("subject", 500)
    val htmlBody = text("html_body")
    val textBody = text("text_body").nullable()
    val contentHash = varchar("content_hash", 64)
    val contentSizeBytes = long("content_size_bytes")
    val submittedAtMillis = long("submitted_at_millis").index()
    val expiresAtMillis = long("expires_at_millis").index()
    val sourceIp = varchar("source_ip", 45)
    val tagsJson = text("tags_json").nullable()
    val metadataJson = text("metadata_json").nullable()

    override val mapping = mapping<Long, EmailMessageRecord> {
        generatedId(id, EmailMessageRecord::id)
        field(messageId, EmailMessageRecord::messageId)
        field(senderEmail, EmailMessageRecord::senderEmail)
        field(subject, EmailMessageRecord::subject)
        field(htmlBody, EmailMessageRecord::htmlBody)
        field(textBody, EmailMessageRecord::textBody)
        field(contentHash, EmailMessageRecord::contentHash)
        field(contentSizeBytes, EmailMessageRecord::contentSizeBytes)
        field(submittedAtMillis, EmailMessageRecord::submittedAtMillis)
        field(expiresAtMillis, EmailMessageRecord::expiresAtMillis)
        field(sourceIp, EmailMessageRecord::sourceIp)
        field(tagsJson, EmailMessageRecord::tagsJson)
        field(metadataJson, EmailMessageRecord::metadataJson)

        construct {
            EmailMessageRecord(
                id = this[id],
                messageId = this[messageId],
                senderEmail = this[senderEmail],
                subject = this[subject],
                htmlBody = this[htmlBody],
                textBody = this[textBody],
                contentHash = this[contentHash],
                contentSizeBytes = this[contentSizeBytes],
                submittedAtMillis = this[submittedAtMillis],
                expiresAtMillis = this[expiresAtMillis],
                sourceIp = this[sourceIp],
                tagsJson = this[tagsJson],
                metadataJson = this[metadataJson]
            )
        }
    }
}
