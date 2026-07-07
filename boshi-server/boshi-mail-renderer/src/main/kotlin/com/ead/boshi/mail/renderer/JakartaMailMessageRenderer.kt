package com.ead.boshi.mail.renderer

import com.ead.boshi.domain.EmailAttachment
import com.ead.boshi.domain.Mailbox
import jakarta.activation.DataHandler
import jakarta.mail.Message
import jakarta.mail.Session
import jakarta.mail.internet.InternetAddress
import jakarta.mail.internet.MimeBodyPart
import jakarta.mail.internet.MimeMessage
import jakarta.mail.internet.MimeMultipart
import jakarta.mail.internet.MimePart
import jakarta.mail.util.ByteArrayDataSource
import io.github.darkryh.katalyst.core.component.Component
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.Date
import java.util.Properties
import org.simplejavamail.utils.mail.dkim.Canonicalization
import org.simplejavamail.utils.mail.dkim.DkimMessage
import org.simplejavamail.utils.mail.dkim.DkimSigner
import org.simplejavamail.utils.mail.dkim.SigningAlgorithm

class JakartaMailMessageRenderer : MailMessageRenderer, Component {
    override fun render(input: RenderEmailInput): RenderedEmail {
        val output = ByteArrayOutputStream()
        val metadata = renderTo(input, output)
        return RenderedEmail(
            bytes = output.toByteArray(),
            messageIdHeader = metadata.messageIdHeader,
            sizeBytes = metadata.sizeBytes,
            sha256 = metadata.sha256
        )
    }

    override fun renderTo(input: RenderEmailInput, output: OutputStream): RenderedEmailMetadata {
        val message = buildMessage(input)
        val outbound = input.dkimIdentity?.let { sign(message, it) } ?: message
        outbound.writeTo(output)
        output.flush()
        val bytes = (output as? ByteArrayOutputStream)?.toByteArray()
        val size = bytes?.size?.toLong() ?: -1L
        val sha256 = bytes?.let(::sha256).orEmpty()
        return RenderedEmailMetadata(
            messageIdHeader = message.getHeader("Message-ID")?.firstOrNull().orEmpty(),
            sizeBytes = size,
            sha256 = sha256
        )
    }

    fun buildMessage(input: RenderEmailInput): MimeMessage {
        require(input.to.isNotEmpty() || input.cc.isNotEmpty() || input.bcc.isNotEmpty()) {
            "At least one rendered recipient is required"
        }
        require(!input.textBody.isNullOrBlank() || !input.htmlBody.isNullOrBlank()) {
            "At least one message body is required"
        }

        val message = MimeMessage(Session.getInstance(Properties()))
        message.setFrom(input.from.toInternetAddress())
        message.setRecipients(Message.RecipientType.TO, input.to.map { it.toInternetAddress() }.toTypedArray())
        if (input.cc.isNotEmpty()) {
            message.setRecipients(Message.RecipientType.CC, input.cc.map { it.toInternetAddress() }.toTypedArray())
        }
        if (input.replyTo.isNotEmpty()) {
            message.replyTo = input.replyTo.map { it.toInternetAddress() }.toTypedArray()
        }
        message.setSubject(input.subject, UTF_8)
        message.sentDate = Date(input.dateMillis)
        message.setHeader("Message-ID", "<${input.messageId}@${input.messageIdDomain}>")
        input.customHeaders.forEach { (name, value) -> message.setHeader(name, value) }

        if (input.attachments.isEmpty()) {
            applyBody(message, input.textBody, input.htmlBody)
        } else {
            val mixed = MimeMultipart("mixed")
            val bodyPart = MimeBodyPart()
            applyBody(bodyPart, input.textBody, input.htmlBody)
            mixed.addBodyPart(bodyPart)
            input.attachments.forEach { mixed.addBodyPart(it.toBodyPart()) }
            message.setContent(mixed)
        }

        message.saveChanges()
        message.setHeader("Message-ID", "<${input.messageId}@${input.messageIdDomain}>")
        return message
    }

    private fun sign(message: MimeMessage, identity: DkimSigningIdentity): MimeMessage {
        val privateKey = java.util.Base64.getDecoder().decode(identity.privateKeyDerBase64)
        val signer = DkimSigner(identity.domain, identity.selector, privateKey.inputStream()).apply {
            setSigningAlgorithm(SigningAlgorithm.SHA256_WITH_RSA)
            headerCanonicalization = Canonicalization.RELAXED
            bodyCanonicalization = Canonicalization.RELAXED
            isCheckDomainKey = false
            lengthParam = false
        }
        return DkimMessage(message, signer)
    }

    // MimePart.getContentType() reads back the Content-Type *header*, which Jakarta Mail only
    // populates when the part is serialized (updateHeaders(), triggered by saveChanges()/writeTo()).
    // Building a throwaway MimeBodyPart and copying its .content/.contentType right after
    // setContent() reads that header before it's ever computed, so it always comes back as the
    // default "text/plain" regardless of the real type — set content directly on the final target
    // (message or body part) instead of round-tripping through a part's not-yet-saved headers.
    private fun applyBody(target: MimePart, textBody: String?, htmlBody: String?) {
        when {
            !textBody.isNullOrBlank() && !htmlBody.isNullOrBlank() -> {
                val alternative = MimeMultipart("alternative")
                alternative.addBodyPart(MimeBodyPart().apply {
                    setText(textBody, UTF_8)
                })
                alternative.addBodyPart(MimeBodyPart().apply {
                    setContent(htmlBody, "text/html; charset=UTF-8")
                })
                target.setContent(alternative)
            }
            !htmlBody.isNullOrBlank() -> target.setContent(htmlBody, "text/html; charset=UTF-8")
            else -> target.setText(textBody.orEmpty(), UTF_8)
        }
    }

    private fun EmailAttachment.toBodyPart(): MimeBodyPart =
        MimeBodyPart().also { part ->
            val bytes = java.util.Base64.getDecoder().decode(contentBase64)
            part.dataHandler = DataHandler(ByteArrayDataSource(bytes, contentType))
            part.fileName = filename
            if (contentId != null) part.setHeader("Content-ID", "<$contentId>")
            part.disposition = if (inline) jakarta.mail.Part.INLINE else jakarta.mail.Part.ATTACHMENT
        }

    private fun Mailbox.toInternetAddress(): InternetAddress =
        InternetAddress(email.value, name, UTF_8)

    private fun sha256(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256")
        return digest.digest(bytes).joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val UTF_8 = "UTF-8"
    }
}
