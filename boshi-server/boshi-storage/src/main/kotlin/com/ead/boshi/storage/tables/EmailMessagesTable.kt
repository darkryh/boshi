package com.ead.boshi.storage.tables

import com.ead.boshi.storage.records.EmailMessageRecord
import io.github.darkryh.katalyst.core.persistence.Table
import io.github.darkryh.katalyst.core.persistence.mapping
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable

object EmailMessagesTable : LongIdTable(DatabaseSchemas.mailTable("email_messages")), Table<Long, EmailMessageRecord> {
    val projectId = varchar("project_id", 128).index()
    val messageId = varchar("message_id", 255).index()
    val senderEmail = varchar("sender_email", 255).index()
    val senderName = varchar("sender_name", 255).nullable()
    val envelopeFrom = varchar("envelope_from", 255)
    val bounceAddress = varchar("bounce_address", 255).nullable()
    val idempotencyKey = varchar("idempotency_key", 255).nullable()
    val idempotencyHash = varchar("idempotency_hash", 64).nullable()
    val priority = varchar("priority", 32)
    val scheduledAtMillis = long("scheduled_at_millis").nullable().index()
    val templateKey = varchar("template_key", 128).nullable()
    val templateVersion = integer("template_version").nullable()
    val subject = varchar("subject", 500)
    val htmlBody = text("html_body")
    val textBody = text("text_body").nullable()
    val replyToJson = text("reply_to_json").nullable()
    val customHeadersJson = text("custom_headers_json").nullable()
    val attachmentsJson = text("attachments_json").nullable()
    val contentHash = varchar("content_hash", 64)
    val contentSizeBytes = long("content_size_bytes")
    val submittedAtMillis = long("submitted_at_millis").index()
    val expiresAtMillis = long("expires_at_millis").index()
    val sourceIp = varchar("source_ip", 45)
    val tagsJson = text("tags_json").nullable()
    val metadataJson = text("metadata_json").nullable()

    init {
        uniqueIndex(projectId, messageId)
        uniqueIndex(projectId, idempotencyKey)
        index(false, projectId, submittedAtMillis)
        index(false, projectId, scheduledAtMillis)
        index(false, projectId, senderEmail)
    }

    override val mapping = mapping<Long, EmailMessageRecord> {
        generatedId(id, EmailMessageRecord::id)
        field(projectId, EmailMessageRecord::projectId)
        field(messageId, EmailMessageRecord::messageId)
        field(senderEmail, EmailMessageRecord::senderEmail)
        field(senderName, EmailMessageRecord::senderName)
        field(envelopeFrom, EmailMessageRecord::envelopeFrom)
        field(bounceAddress, EmailMessageRecord::bounceAddress)
        field(idempotencyKey, EmailMessageRecord::idempotencyKey)
        field(idempotencyHash, EmailMessageRecord::idempotencyHash)
        field(priority, EmailMessageRecord::priority)
        field(scheduledAtMillis, EmailMessageRecord::scheduledAtMillis)
        field(templateKey, EmailMessageRecord::templateKey)
        field(templateVersion, EmailMessageRecord::templateVersion)
        field(subject, EmailMessageRecord::subject)
        field(htmlBody, EmailMessageRecord::htmlBody)
        field(textBody, EmailMessageRecord::textBody)
        field(replyToJson, EmailMessageRecord::replyToJson)
        field(customHeadersJson, EmailMessageRecord::customHeadersJson)
        field(attachmentsJson, EmailMessageRecord::attachmentsJson)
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
                projectId = this[projectId],
                messageId = this[messageId],
                senderEmail = this[senderEmail],
                senderName = this[senderName],
                envelopeFrom = this[envelopeFrom],
                bounceAddress = this[bounceAddress],
                idempotencyKey = this[idempotencyKey],
                idempotencyHash = this[idempotencyHash],
                priority = this[priority],
                scheduledAtMillis = this[scheduledAtMillis],
                templateKey = this[templateKey],
                templateVersion = this[templateVersion],
                subject = this[subject],
                htmlBody = this[htmlBody],
                textBody = this[textBody],
                replyToJson = this[replyToJson],
                customHeadersJson = this[customHeadersJson],
                attachmentsJson = this[attachmentsJson],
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
