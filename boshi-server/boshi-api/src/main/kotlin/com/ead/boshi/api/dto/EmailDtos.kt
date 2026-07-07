package com.ead.boshi.api.dto

import kotlinx.serialization.Serializable

@Serializable
data class SubmitEmailRequest(
    val from: MailboxRequest,
    val to: List<MailboxRequest> = emptyList(),
    val cc: List<MailboxRequest> = emptyList(),
    val bcc: List<MailboxRequest> = emptyList(),
    val replyTo: List<MailboxRequest> = emptyList(),
    val content: EmailContentRequest? = null,
    val template: TemplateEmailRequest? = null,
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
data class EmailContentRequest(
    val subject: String,
    val html: String? = null,
    val text: String? = null
)

@Serializable
data class TemplateEmailRequest(
    val key: String,
    val variables: Map<String, String> = emptyMap()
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

@Serializable
data class CreateEmailTemplateRequest(
    val key: String,
    val name: String,
    val description: String? = null,
    val subject: String,
    val html: String? = null,
    val text: String? = null
)

@Serializable
data class EmailTemplateResponse(
    val key: String,
    val version: Int,
    val status: String
)

@Serializable
data class CreateSenderIdentityRequest(
    val email: String? = null,
    val domain: String,
    val displayName: String? = null
)

@Serializable
data class SenderIdentityResponse(
    val email: String? = null,
    val domain: String,
    val status: String
)

@Serializable
data class ActivateSenderIdentityRequest(
    val email: String? = null,
    val domain: String,
    val displayName: String? = null
)

@Serializable
data class CreateProjectRequest(
    val projectKey: String,
    val name: String
)

@Serializable
data class ProjectResponse(
    val projectId: String,
    val projectKey: String,
    val name: String,
    val status: String
)

@Serializable
data class CreateProjectApiKeyRequest(
    val name: String
)

@Serializable
data class CreatedProjectApiKeyResponse(
    val projectId: String,
    val name: String,
    val key: String,
    val prefix: String
)
