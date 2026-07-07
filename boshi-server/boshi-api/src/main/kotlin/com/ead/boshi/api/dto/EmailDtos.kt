package com.ead.boshi.api.dto

import kotlinx.serialization.Serializable

@Serializable
data class SubmitEmailRequest(
    val from: MailboxRequest? = null,
    val fromEmail: String? = null,
    val to: List<String> = emptyList(),
    val toMailboxes: List<MailboxRequest> = emptyList(),
    val cc: List<MailboxRequest> = emptyList(),
    val bcc: List<MailboxRequest> = emptyList(),
    val replyTo: List<MailboxRequest> = emptyList(),
    val recipient: String? = null,
    val subject: String,
    val html: String? = null,
    val text: String? = null,
    val headers: Map<String, String> = emptyMap(),
    val attachments: List<AttachmentRequest> = emptyList(),
    val idempotencyKey: String? = null,
    val tags: List<String>? = null,
    val metadata: Map<String, String>? = null
)

@Serializable
data class MailboxRequest(
    val email: String,
    val name: String? = null
)

@Serializable
data class AttachmentRequest(
    val filename: String,
    val contentType: String,
    val contentBase64: String,
    val contentId: String? = null,
    val inline: Boolean = false
)

@Serializable
data class SubmitEmailResponse(
    val messageId: String,
    val status: String,
    val recipients: Int
)

@Serializable
data class EmailStatusResponse(
    val messageId: String,
    val status: String,
    val recipients: List<RecipientStatusResponse>
)

@Serializable
data class RecipientStatusResponse(
    val recipient: String,
    val status: String,
    val attempts: Int,
    val nextAttemptAtMillis: Long? = null,
    val lastErrorKind: String? = null,
    val lastErrorMessage: String? = null,
    val deliveredAtMillis: Long? = null
)

@Serializable
data class EmailSummaryResponse(
    val messageId: String,
    val sender: String,
    val subject: String,
    val submittedAtMillis: Long,
    val status: String,
    val recipients: List<String>,
    val tagsJson: String? = null
)

@Serializable
data class EmailStatsResponse(
    val totalMessages: Long,
    val queuedRecipients: Long,
    val deliveringRecipients: Long,
    val deliveredRecipients: Long,
    val temporaryFailedRecipients: Long,
    val permanentFailedRecipients: Long
)
