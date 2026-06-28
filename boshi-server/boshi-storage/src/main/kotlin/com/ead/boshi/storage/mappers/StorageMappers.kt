package com.ead.boshi.storage.mappers

import com.ead.boshi.domain.DeliveryAttempt
import com.ead.boshi.domain.DeliveryFailureKind
import com.ead.boshi.domain.DeliveryMode
import com.ead.boshi.domain.DeliveryStatus
import com.ead.boshi.domain.EmailAddress
import com.ead.boshi.domain.EmailContent
import com.ead.boshi.domain.EmailMessage
import com.ead.boshi.domain.EmailRecipient
import com.ead.boshi.domain.MessageId
import com.ead.boshi.domain.MxRecord
import com.ead.boshi.storage.records.DeliveryAttemptRecord
import com.ead.boshi.storage.records.EmailMessageRecord
import com.ead.boshi.storage.records.EmailRecipientRecord
import com.ead.boshi.storage.records.MxRecordRecord

fun EmailMessage.toRecord(): EmailMessageRecord = EmailMessageRecord(
    id = id,
    messageId = messageId.value,
    senderEmail = sender.value,
    subject = content.subject,
    htmlBody = content.htmlBody,
    textBody = content.textBody,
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
    content = EmailContent(subject, htmlBody, textBody),
    contentHash = contentHash,
    submittedAtMillis = submittedAtMillis,
    expiresAtMillis = expiresAtMillis,
    sourceIp = sourceIp,
    tagsJson = tagsJson,
    metadataJson = metadataJson
)

fun EmailRecipient.toRecord(): EmailRecipientRecord = EmailRecipientRecord(
    id = id,
    messageId = messageId.value,
    recipientEmail = recipient.value,
    status = status.name,
    nextAttemptAtMillis = nextAttemptAtMillis,
    attemptCount = attemptCount,
    lastErrorKind = lastErrorKind?.name,
    lastErrorMessage = lastErrorMessage,
    deliveredAtMillis = deliveredAtMillis,
    createdAtMillis = createdAtMillis,
    updatedAtMillis = updatedAtMillis
)

fun EmailRecipientRecord.toDomain(): EmailRecipient = EmailRecipient(
    id = id,
    messageId = MessageId(messageId),
    recipient = EmailAddress.parse(recipientEmail),
    status = DeliveryStatus.valueOf(status),
    nextAttemptAtMillis = nextAttemptAtMillis,
    attemptCount = attemptCount,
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
