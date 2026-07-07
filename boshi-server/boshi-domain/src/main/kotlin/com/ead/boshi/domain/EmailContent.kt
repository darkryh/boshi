package com.ead.boshi.domain

data class EmailContent(
    val subject: String,
    val htmlBody: String = "",
    val textBody: String? = null,
    val fromName: String? = null,
    val replyTo: List<Mailbox> = emptyList(),
    val customHeaders: Map<String, String> = emptyMap(),
    val attachments: List<EmailAttachment> = emptyList()
) {
    init {
        require(subject.isNotBlank()) { "Subject cannot be blank" }
        require(subject.length <= MAX_SUBJECT_LENGTH) { "Subject cannot exceed $MAX_SUBJECT_LENGTH characters" }
        require(!subject.hasHeaderBreak()) { "Subject cannot contain CR or LF" }
        require(htmlBody.isNotBlank() || !textBody.isNullOrBlank()) { "Email body cannot be blank" }
        require(htmlBody.length <= MAX_BODY_LENGTH) { "HTML body cannot exceed $MAX_BODY_LENGTH characters" }
        require((textBody?.length ?: 0) <= MAX_BODY_LENGTH) { "Text body cannot exceed $MAX_BODY_LENGTH characters" }
        require(customHeaders.size <= MAX_CUSTOM_HEADERS) { "Too many custom headers" }
        customHeaders.forEach { (name, value) ->
            require(name.matches(headerNamePattern)) { "Invalid custom header name: $name" }
            require(name.startsWith("X-", ignoreCase = true)) { "Custom headers must start with X-" }
            require(!value.hasHeaderBreak()) { "Custom header values cannot contain CR or LF" }
            require(value.length <= MAX_HEADER_VALUE_LENGTH) { "Custom header value too long" }
        }
        require(attachments.size <= MAX_ATTACHMENTS) { "Too many attachments" }
        attachments.forEach { it.validate() }
    }

    val sizeBytes: Long = (
        subject.toByteArray().size +
            htmlBody.toByteArray().size +
            (textBody?.toByteArray()?.size ?: 0) +
            attachments.sumOf { it.sizeBytes }
        ).toLong()

    companion object {
        const val MAX_SUBJECT_LENGTH = 500
        const val MAX_BODY_LENGTH = 1_000_000
        const val MAX_CUSTOM_HEADERS = 50
        const val MAX_HEADER_VALUE_LENGTH = 2_000
        const val MAX_ATTACHMENTS = 25
        const val MAX_ATTACHMENT_BYTES = 10 * 1024 * 1024

        private val headerNamePattern = Regex("^[A-Za-z0-9-]+$")
    }
}

data class Mailbox(
    val email: EmailAddress,
    val name: String? = null
) {
    init {
        require(name == null || !name.hasHeaderBreak()) { "Mailbox display name cannot contain CR or LF" }
        require(name == null || name.length <= 200) { "Mailbox display name too long" }
    }
}

data class EmailAttachment(
    val filename: String,
    val contentType: String,
    val contentBase64: String,
    val contentId: String? = null,
    val inline: Boolean = false
) {
    val sizeBytes: Int
        get() = contentBase64.length

    fun validate() {
        require(filename.isNotBlank()) { "Attachment filename cannot be blank" }
        require(!filename.hasHeaderBreak()) { "Attachment filename cannot contain CR or LF" }
        require(filename.length <= 255) { "Attachment filename too long" }
        require(contentType.matches(Regex("^[A-Za-z0-9!#$&^_.+-]+/[A-Za-z0-9!#$&^_.+-]+$"))) {
            "Invalid attachment content type"
        }
        require(contentBase64.isNotBlank()) { "Attachment content cannot be blank" }
        require(contentBase64.length <= EmailContent.MAX_ATTACHMENT_BYTES * 2) { "Attachment content too large" }
        require(contentId == null || !contentId.hasHeaderBreak()) { "Attachment content ID cannot contain CR or LF" }
    }
}

fun String.hasHeaderBreak(): Boolean = any { it == '\r' || it == '\n' }
