package com.ead.boshi.application.usecases

data class SubmitEmailCommand(
    val from: String,
    val to: List<String>,
    val subject: String,
    val html: String,
    val text: String? = null,
    val tagsJson: String? = null,
    val metadataJson: String? = null,
    val sourceIp: String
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
