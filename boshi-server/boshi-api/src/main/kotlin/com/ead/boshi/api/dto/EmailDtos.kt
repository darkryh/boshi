package com.ead.boshi.api.dto

import kotlinx.serialization.Serializable

@Serializable
data class SubmitEmailRequest(
    val from: String,
    val to: List<String> = emptyList(),
    val recipient: String? = null,
    val subject: String,
    val html: String,
    val text: String? = null,
    val tags: List<String>? = null,
    val metadata: Map<String, String>? = null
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
