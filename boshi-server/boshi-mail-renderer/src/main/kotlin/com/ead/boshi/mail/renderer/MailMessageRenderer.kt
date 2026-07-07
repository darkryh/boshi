package com.ead.boshi.mail.renderer

import com.ead.boshi.domain.EmailAttachment
import com.ead.boshi.domain.Mailbox
import java.io.OutputStream

interface MailMessageRenderer {
    fun render(input: RenderEmailInput): RenderedEmail
    fun renderTo(input: RenderEmailInput, output: OutputStream): RenderedEmailMetadata
}

data class RenderEmailInput(
    val envelopeFrom: String,
    val from: Mailbox,
    val to: List<Mailbox>,
    val cc: List<Mailbox> = emptyList(),
    val bcc: List<Mailbox> = emptyList(),
    val replyTo: List<Mailbox> = emptyList(),
    val subject: String,
    val textBody: String?,
    val htmlBody: String?,
    val attachments: List<EmailAttachment> = emptyList(),
    val customHeaders: Map<String, String> = emptyMap(),
    val messageId: String,
    val messageIdDomain: String,
    val dateMillis: Long,
    val dkimIdentity: DkimSigningIdentity? = null
)

data class DkimSigningIdentity(
    val domain: String,
    val selector: String,
    val privateKeyDerBase64: String
)

data class RenderedEmail(
    val bytes: ByteArray,
    val messageIdHeader: String,
    val sizeBytes: Long,
    val sha256: String
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false

        other as RenderedEmail

        if (sizeBytes != other.sizeBytes) return false
        if (!bytes.contentEquals(other.bytes)) return false
        if (messageIdHeader != other.messageIdHeader) return false
        if (sha256 != other.sha256) return false

        return true
    }

    override fun hashCode(): Int {
        var result = sizeBytes.hashCode()
        result = 31 * result + bytes.contentHashCode()
        result = 31 * result + messageIdHeader.hashCode()
        result = 31 * result + sha256.hashCode()
        return result
    }
}

data class RenderedEmailMetadata(
    val messageIdHeader: String,
    val sizeBytes: Long,
    val sha256: String
)
