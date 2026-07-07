package com.ead.boshi.storage.mappers

import com.ead.boshi.domain.DeliveryAttempt
import com.ead.boshi.domain.DeliveryFailureKind
import com.ead.boshi.domain.DeliveryMode
import com.ead.boshi.domain.DeliveryStatus
import com.ead.boshi.domain.DomainDeliveryState
import com.ead.boshi.domain.DomainDeliveryStatus
import com.ead.boshi.domain.EmailAttachment
import com.ead.boshi.domain.EmailAddress
import com.ead.boshi.domain.EmailContent
import com.ead.boshi.domain.EmailMessage
import com.ead.boshi.domain.EmailRecipient
import com.ead.boshi.domain.Mailbox
import com.ead.boshi.domain.MessagePriority
import com.ead.boshi.domain.MessageId
import com.ead.boshi.domain.MxRecord
import com.ead.boshi.domain.RecipientKind
import com.ead.boshi.domain.SuppressionEntry
import com.ead.boshi.domain.SuppressionReason
import com.ead.boshi.storage.records.DeliveryAttemptRecord
import com.ead.boshi.storage.records.DomainDeliveryStateRecord
import com.ead.boshi.storage.records.EmailMessageRecord
import com.ead.boshi.storage.records.EmailRecipientRecord
import com.ead.boshi.storage.records.MxRecordRecord
import com.ead.boshi.storage.records.SuppressionEntryRecord
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

fun EmailMessage.toRecord(): EmailMessageRecord = EmailMessageRecord(
    id = id,
    messageId = messageId.value,
    senderEmail = sender.value,
    senderName = senderName,
    envelopeFrom = envelopeFrom.value,
    bounceAddress = bounceAddress?.value,
    idempotencyKey = idempotencyKey,
    idempotencyHash = idempotencyHash,
    priority = priority.name,
    scheduledAtMillis = scheduledAtMillis,
    subject = content.subject,
    htmlBody = content.htmlBody,
    textBody = content.textBody,
    replyToJson = content.replyTo.encodeMailboxes(),
    customHeadersJson = content.customHeaders.encodeMap(),
    attachmentsJson = content.attachments.encodeAttachments(),
    contentHash = contentHash,
    contentSizeBytes = content.sizeBytes,
    submittedAtMillis = submittedAtMillis,
    expiresAtMillis = expiresAtMillis,
    sourceIp = sourceIp,
    tagsJson = tagsJson,
    metadataJson = metadataJson
)

fun EmailMessageRecord.toDomain(): EmailMessage = EmailMessage(
    id = id,
    messageId = MessageId(messageId),
    sender = EmailAddress.parse(senderEmail),
    content = EmailContent(
        subject = subject,
        htmlBody = htmlBody,
        textBody = textBody,
        fromName = senderName,
        replyTo = replyToJson.decodeMailboxes(),
        customHeaders = customHeadersJson.decodeMap(),
        attachments = attachmentsJson.decodeAttachments()
    ),
    contentHash = contentHash,
    submittedAtMillis = submittedAtMillis,
    expiresAtMillis = expiresAtMillis,
    sourceIp = sourceIp,
    senderName = senderName,
    envelopeFrom = EmailAddress.parse(envelopeFrom),
    bounceAddress = bounceAddress?.let(EmailAddress::parse),
    idempotencyKey = idempotencyKey,
    idempotencyHash = idempotencyHash,
    priority = MessagePriority.valueOf(priority),
    scheduledAtMillis = scheduledAtMillis,
    tagsJson = tagsJson,
    metadataJson = metadataJson
)

fun EmailRecipient.toRecord(): EmailRecipientRecord = EmailRecipientRecord(
    id = id,
    recipientId = recipientId,
    messageId = messageId.value,
    recipientEmail = recipient.value,
    recipientName = recipientName,
    recipientKind = kind.name,
    status = status.name,
    nextAttemptAtMillis = nextAttemptAtMillis,
    leaseOwner = leaseOwner,
    leaseExpiresAtMillis = leaseExpiresAtMillis,
    attemptCount = attemptCount,
    lastSmtpReplyCode = lastSmtpReplyCode,
    lastSmtpReplyText = lastSmtpReplyText,
    lastEnhancedStatusCode = lastEnhancedStatusCode,
    lastErrorKind = lastErrorKind?.name,
    lastErrorMessage = lastErrorMessage,
    deliveredAtMillis = deliveredAtMillis,
    createdAtMillis = createdAtMillis,
    updatedAtMillis = updatedAtMillis
)

fun EmailRecipientRecord.toDomain(): EmailRecipient = EmailRecipient(
    id = id,
    recipientId = recipientId,
    messageId = MessageId(messageId),
    recipient = EmailAddress.parse(recipientEmail),
    recipientName = recipientName,
    kind = RecipientKind.valueOf(recipientKind),
    status = DeliveryStatus.valueOf(status),
    nextAttemptAtMillis = nextAttemptAtMillis,
    leaseOwner = leaseOwner,
    leaseExpiresAtMillis = leaseExpiresAtMillis,
    attemptCount = attemptCount,
    lastSmtpReplyCode = lastSmtpReplyCode,
    lastSmtpReplyText = lastSmtpReplyText,
    lastEnhancedStatusCode = lastEnhancedStatusCode,
    lastErrorKind = lastErrorKind?.let(DeliveryFailureKind::valueOf),
    lastErrorMessage = lastErrorMessage,
    deliveredAtMillis = deliveredAtMillis,
    createdAtMillis = createdAtMillis,
    updatedAtMillis = updatedAtMillis
)

fun DeliveryAttempt.toRecord(): DeliveryAttemptRecord = DeliveryAttemptRecord(
    id = id,
    messageId = messageId.value,
    recipientId = recipientId,
    attemptNumber = attemptNumber,
    transportMode = transportMode.name,
    mxHost = mxHost,
    mxPriority = mxPriority,
    port = port,
    startedAtMillis = startedAtMillis,
    finishedAtMillis = finishedAtMillis,
    smtpReplyCode = smtpReplyCode,
    smtpReplyText = smtpReplyText,
    failureKind = failureKind?.name,
    resultStatus = resultStatus.name
)

fun DeliveryAttemptRecord.toDomain(): DeliveryAttempt = DeliveryAttempt(
    id = id,
    messageId = MessageId(messageId),
    recipientId = recipientId,
    attemptNumber = attemptNumber,
    transportMode = DeliveryMode.valueOf(transportMode),
    mxHost = mxHost,
    mxPriority = mxPriority,
    port = port,
    startedAtMillis = startedAtMillis,
    finishedAtMillis = finishedAtMillis,
    smtpReplyCode = smtpReplyCode,
    smtpReplyText = smtpReplyText,
    failureKind = failureKind?.let(DeliveryFailureKind::valueOf),
    resultStatus = DeliveryStatus.valueOf(resultStatus)
)

fun MxRecord.toRecord(): MxRecordRecord = MxRecordRecord(
    id = id,
    domain = domain,
    host = host,
    priority = priority,
    resolvedAtMillis = resolvedAtMillis,
    expiresAtMillis = expiresAtMillis,
    failedAttempts = failedAttempts,
    lastFailedAtMillis = lastFailedAtMillis
)

fun MxRecordRecord.toDomain(): MxRecord = MxRecord(
    id = id,
    domain = domain,
    host = host,
    priority = priority,
    resolvedAtMillis = resolvedAtMillis,
    expiresAtMillis = expiresAtMillis,
    failedAttempts = failedAttempts,
    lastFailedAtMillis = lastFailedAtMillis
)

fun SuppressionEntry.toRecord(): SuppressionEntryRecord = SuppressionEntryRecord(
    id = id,
    email = email.value,
    reason = reason.name,
    source = source,
    createdAtMillis = createdAtMillis,
    expiresAtMillis = expiresAtMillis
)

fun SuppressionEntryRecord.toDomain(): SuppressionEntry = SuppressionEntry(
    id = id,
    email = EmailAddress.parse(email),
    reason = SuppressionReason.valueOf(reason),
    source = source,
    createdAtMillis = createdAtMillis,
    expiresAtMillis = expiresAtMillis
)

fun DomainDeliveryState.toRecord(): DomainDeliveryStateRecord = DomainDeliveryStateRecord(
    id = id,
    domain = domain.lowercase(),
    status = status.name,
    consecutiveTemporaryFailures = consecutiveTemporaryFailures,
    consecutivePermanentFailures = consecutivePermanentFailures,
    lastSuccessAtMillis = lastSuccessAtMillis,
    lastFailureAtMillis = lastFailureAtMillis,
    pausedUntilMillis = pausedUntilMillis,
    updatedAtMillis = updatedAtMillis
)

fun DomainDeliveryStateRecord.toDomain(): DomainDeliveryState = DomainDeliveryState(
    id = id,
    domain = domain,
    status = DomainDeliveryStatus.valueOf(status),
    consecutiveTemporaryFailures = consecutiveTemporaryFailures,
    consecutivePermanentFailures = consecutivePermanentFailures,
    lastSuccessAtMillis = lastSuccessAtMillis,
    lastFailureAtMillis = lastFailureAtMillis,
    pausedUntilMillis = pausedUntilMillis,
    updatedAtMillis = updatedAtMillis
)

private fun List<Mailbox>.encodeMailboxes(): String? =
    if (isEmpty()) null else joinToString("\n") { "${it.email.value}\t${it.name.orEmpty().enc()}" }

private fun String?.decodeMailboxes(): List<Mailbox> =
    if (isNullOrBlank()) emptyList() else lineSequence().filter { it.isNotBlank() }.map {
        val parts = it.split('\t', limit = 2)
        Mailbox(
            email = EmailAddress.parse(parts[0]),
            name = parts.getOrNull(1)?.dec()?.ifBlank { null }
        )
    }.toList()

private fun Map<String, String>.encodeMap(): String? =
    if (isEmpty()) null else entries.joinToString("\n") { "${it.key.enc()}\t${it.value.enc()}" }

private fun String?.decodeMap(): Map<String, String> =
    if (isNullOrBlank()) emptyMap() else lineSequence().filter { it.isNotBlank() }.associate {
        val parts = it.split('\t', limit = 2)
        parts[0].dec() to parts.getOrElse(1) { "" }.dec()
    }

private fun List<EmailAttachment>.encodeAttachments(): String? =
    if (isEmpty()) null else joinToString("\n") {
        listOf(
            it.filename,
            it.contentType,
            it.contentBase64,
            it.contentId.orEmpty(),
            it.inline.toString()
        ).joinToString("\t") { part -> part.enc() }
    }

private fun String?.decodeAttachments(): List<EmailAttachment> =
    if (isNullOrBlank()) emptyList() else lineSequence().filter { it.isNotBlank() }.map {
        val parts = it.split('\t').map(String::dec)
        EmailAttachment(
            filename = parts[0],
            contentType = parts[1],
            contentBase64 = parts[2],
            contentId = parts.getOrNull(3)?.ifBlank { null },
            inline = parts.getOrNull(4)?.toBooleanStrictOrNull() ?: false
        )
    }.toList()

private fun String.enc(): String = URLEncoder.encode(this, StandardCharsets.UTF_8)
private fun String.dec(): String = URLDecoder.decode(this, StandardCharsets.UTF_8)
