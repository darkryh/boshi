package com.ead.boshi.domain

data class EmailContent(
    val subject: String,
    val htmlBody: String,
    val textBody: String? = null
) {
    init {
        require(subject.isNotBlank()) { "Subject cannot be blank" }
        require(subject.length <= MAX_SUBJECT_LENGTH) { "Subject cannot exceed $MAX_SUBJECT_LENGTH characters" }
        require(htmlBody.isNotBlank() || !textBody.isNullOrBlank()) { "Email body cannot be blank" }
        require(htmlBody.length <= MAX_BODY_LENGTH) { "HTML body cannot exceed $MAX_BODY_LENGTH characters" }
        require((textBody?.length ?: 0) <= MAX_BODY_LENGTH) { "Text body cannot exceed $MAX_BODY_LENGTH characters" }
    }

    val sizeBytes: Long = (subject.toByteArray().size + htmlBody.toByteArray().size + (textBody?.toByteArray()?.size ?: 0)).toLong()

    companion object {
        const val MAX_SUBJECT_LENGTH = 500
        const val MAX_BODY_LENGTH = 1_000_000
    }
}
