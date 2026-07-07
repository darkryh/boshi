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
import com.ead.boshi.domain.EmailTemplate
import com.ead.boshi.domain.EmailTemplateVersion
import com.ead.boshi.domain.Mailbox
import com.ead.boshi.domain.MessagePriority
import com.ead.boshi.domain.MessageId
import com.ead.boshi.domain.MxRecord
import com.ead.boshi.domain.Project
import com.ead.boshi.domain.ProjectApiKey
import com.ead.boshi.domain.ProjectStatus
import com.ead.boshi.domain.RecipientKind
import com.ead.boshi.domain.SenderIdentity
import com.ead.boshi.domain.SenderIdentityStatus
import com.ead.boshi.domain.SuppressionEntry
import com.ead.boshi.domain.SuppressionReason
import com.ead.boshi.domain.ApiKeyStatus
import com.ead.boshi.storage.records.DeliveryAttemptRecord
import com.ead.boshi.storage.records.DomainDeliveryStateRecord
import com.ead.boshi.storage.records.EmailMessageRecord
import com.ead.boshi.storage.records.EmailRecipientRecord
import com.ead.boshi.storage.records.EmailTemplateRecord
import com.ead.boshi.storage.records.EmailTemplateVersionRecord
import com.ead.boshi.storage.records.MxRecordRecord
import com.ead.boshi.storage.records.ProjectApiKeyRecord
import com.ead.boshi.storage.records.ProjectRecord
import com.ead.boshi.storage.records.SenderIdentityRecord
import com.ead.boshi.storage.records.SuppressionEntryRecord
import com.ead.boshi.domain.TemplateVersionStatus
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

fun EmailMessage.toRecord(): EmailMessageRecord = EmailMessageRecord(
    id = id,
    projectId = projectId,
    messageId = messageId.value,
    senderEmail = sender.value,
    senderName = senderName,
    envelopeFrom = envelopeFrom.value,
    bounceAddress = bounceAddress?.value,
    idempotencyKey = idempotencyKey,
    idempotencyHash = idempotencyHash,
    priority = priority.name,
    scheduledAtMillis = scheduledAtMillis,
    templateKey = templateKey,
    templateVersion = templateVersion,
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
    projectId = projectId,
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
    templateKey = templateKey,
    templateVersion = templateVersion,
    tagsJson = tagsJson,
    metadataJson = metadataJson
)

fun EmailRecipient.toRecord(): EmailRecipientRecord = EmailRecipientRecord(
    id = id,
    projectId = projectId,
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
    projectId = projectId,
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
    projectId = projectId,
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
    projectId = projectId,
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
    projectId = projectId,
    email = email.value,
    reason = reason.name,
    source = source,
    createdAtMillis = createdAtMillis,
    expiresAtMillis = expiresAtMillis
)

fun SuppressionEntryRecord.toDomain(): SuppressionEntry = SuppressionEntry(
    id = id,
    projectId = projectId,
    email = EmailAddress.parse(email),
    reason = SuppressionReason.valueOf(reason),
    source = source,
    createdAtMillis = createdAtMillis,
    expiresAtMillis = expiresAtMillis
)

fun DomainDeliveryState.toRecord(): DomainDeliveryStateRecord = DomainDeliveryStateRecord(
    id = id,
    projectId = projectId,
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
    projectId = projectId,
    domain = domain,
    status = DomainDeliveryStatus.valueOf(status),
    consecutiveTemporaryFailures = consecutiveTemporaryFailures,
    consecutivePermanentFailures = consecutivePermanentFailures,
    lastSuccessAtMillis = lastSuccessAtMillis,
    lastFailureAtMillis = lastFailureAtMillis,
    pausedUntilMillis = pausedUntilMillis,
    updatedAtMillis = updatedAtMillis
)

fun Project.toRecord(): ProjectRecord = ProjectRecord(
    id = id,
    projectId = projectId,
    projectKey = projectKey,
    name = name,
    status = status.name,
    createdAtMillis = createdAtMillis,
    updatedAtMillis = updatedAtMillis
)

fun ProjectRecord.toDomain(): Project = Project(
    id = id,
    projectId = projectId,
    projectKey = projectKey,
    name = name,
    status = ProjectStatus.valueOf(status),
    createdAtMillis = createdAtMillis,
    updatedAtMillis = updatedAtMillis
)

fun ProjectApiKey.toRecord(): ProjectApiKeyRecord = ProjectApiKeyRecord(
    id = id,
    projectId = projectId,
    keyPrefix = keyPrefix,
    keyHash = keyHash,
    name = name,
    status = status.name,
    createdAtMillis = createdAtMillis,
    lastUsedAtMillis = lastUsedAtMillis,
    revokedAtMillis = revokedAtMillis
)

fun ProjectApiKeyRecord.toDomain(): ProjectApiKey = ProjectApiKey(
    id = id,
    projectId = projectId,
    keyPrefix = keyPrefix,
    keyHash = keyHash,
    name = name,
    status = ApiKeyStatus.valueOf(status),
    createdAtMillis = createdAtMillis,
    lastUsedAtMillis = lastUsedAtMillis,
    revokedAtMillis = revokedAtMillis
)

fun SenderIdentity.toRecord(): SenderIdentityRecord = SenderIdentityRecord(
    id = id,
    projectId = projectId,
    email = email?.value,
    domain = domain.lowercase(),
    displayName = displayName,
    status = status.name,
    createdAtMillis = createdAtMillis,
    updatedAtMillis = updatedAtMillis
)

fun SenderIdentityRecord.toDomain(): SenderIdentity = SenderIdentity(
    id = id,
    projectId = projectId,
    email = email?.let(EmailAddress::parse),
    domain = domain,
    displayName = displayName,
    status = SenderIdentityStatus.valueOf(status),
    createdAtMillis = createdAtMillis,
    updatedAtMillis = updatedAtMillis
)

fun EmailTemplate.toRecord(): EmailTemplateRecord = EmailTemplateRecord(
    id = id,
    projectId = projectId,
    templateKey = templateKey,
    name = name,
    description = description,
    createdAtMillis = createdAtMillis,
    updatedAtMillis = updatedAtMillis
)

fun EmailTemplateRecord.toDomain(): EmailTemplate = EmailTemplate(
    id = id,
    projectId = projectId,
    templateKey = templateKey,
    name = name,
    description = description,
    createdAtMillis = createdAtMillis,
    updatedAtMillis = updatedAtMillis
)

fun EmailTemplateVersion.toRecord(): EmailTemplateVersionRecord = EmailTemplateVersionRecord(
    id = id,
    projectId = projectId,
    templateId = templateId,
    templateKey = templateKey,
    version = version,
    status = status.name,
    subjectTemplate = subjectTemplate,
    htmlTemplate = htmlTemplate,
    textTemplate = textTemplate,
    requiredVariablesJson = requiredVariablesJson,
    createdAtMillis = createdAtMillis,
    activatedAtMillis = activatedAtMillis
)

fun EmailTemplateVersionRecord.toDomain(): EmailTemplateVersion = EmailTemplateVersion(
    id = id,
    projectId = projectId,
    templateId = templateId,
    templateKey = templateKey,
    version = version,
    status = TemplateVersionStatus.valueOf(status),
    subjectTemplate = subjectTemplate,
    htmlTemplate = htmlTemplate,
    textTemplate = textTemplate,
    requiredVariablesJson = requiredVariablesJson,
    createdAtMillis = createdAtMillis,
    activatedAtMillis = activatedAtMillis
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
