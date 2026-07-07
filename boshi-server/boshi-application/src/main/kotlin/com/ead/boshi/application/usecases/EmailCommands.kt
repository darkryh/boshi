package com.ead.boshi.application.usecases

data class SubmitEmailCommand(
    val projectId: String = "default",
    val from: String,
    val fromName: String? = null,
    val to: List<String>,
    val toMailboxes: List<MailboxCommand> = emptyList(),
    val cc: List<MailboxCommand> = emptyList(),
    val bcc: List<MailboxCommand> = emptyList(),
    val replyTo: List<MailboxCommand> = emptyList(),
    val content: EmailContentCommand? = null,
    val template: TemplateEmailCommand? = null,
    val headers: Map<String, String> = emptyMap(),
    val attachments: List<AttachmentCommand> = emptyList(),
    val idempotencyKey: String? = null,
    val tagsJson: String? = null,
    val metadataJson: String? = null,
    val sourceIp: String
) {
    val subject: String
        get() = requireNotNull(content) { "Rendered content is not available before template resolution" }.subject
    val html: String?
        get() = content?.html
    val text: String?
        get() = content?.text
}

data class EmailContentCommand(
    val subject: String,
    val html: String? = null,
    val text: String? = null
)

data class TemplateEmailCommand(
    val key: String,
    val variables: Map<String, String> = emptyMap()
)

data class MailboxCommand(
    val email: String,
    val name: String? = null
)

data class AttachmentCommand(
    val filename: String,
    val contentType: String,
    val contentBase64: String,
    val contentId: String? = null,
    val inline: Boolean = false
)

data class SubmitEmailResult(
    val messageId: String,
    val status: String,
    val recipients: Int
)

data class EmailStatusResult(
    val messageId: String,
    val status: String,
    val recipients: List<RecipientStatusResult>
)

data class RecipientStatusResult(
    val recipient: String,
    val status: String,
    val attempts: Int,
    val nextAttemptAtMillis: Long?,
    val lastErrorKind: String?,
    val lastErrorMessage: String?,
    val deliveredAtMillis: Long?
)

data class EmailSummaryResult(
    val messageId: String,
    val sender: String,
    val subject: String,
    val submittedAtMillis: Long,
    val status: String,
    val recipients: List<String>,
    val tagsJson: String?
)

data class EmailStatsResult(
    val totalMessages: Long,
    val queuedRecipients: Long,
    val deliveringRecipients: Long,
    val deliveredRecipients: Long,
    val temporaryFailedRecipients: Long,
    val permanentFailedRecipients: Long
)

data class ProcessingResult(
    val processed: Long,
    val delivered: Long,
    val temporaryFailed: Long,
    val permanentFailed: Long
)
