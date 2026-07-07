package com.ead.boshi.mail.renderer

import com.ead.boshi.domain.EmailAddress
import com.ead.boshi.domain.Mailbox
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.security.KeyPairGenerator
import java.security.interfaces.RSAPrivateKey
import java.util.Base64

class JakartaMailMessageRendererTest {
    private val renderer = JakartaMailMessageRenderer()

    @Test
    fun `renders multipart alternative and does not leak bcc header`() {
        val rendered = renderer.render(
            baseInput(
                textBody = "Hello text",
                htmlBody = "<p>Hello html</p>",
                bcc = listOf(Mailbox(EmailAddress.parse("hidden@example.com"), "Hidden"))
            )
        )

        val message = rendered.bytes.toString(Charsets.UTF_8)
        assertTrue(message.contains("multipart/alternative"))
        assertTrue(message.contains("Subject: =?UTF-8?Q?Bienvenido_=C3=B1?=") || message.contains("Subject: Bienvenido"))
        assertFalse(message.contains("Bcc:", ignoreCase = true))
        assertFalse(message.contains("hidden@example.com"))
    }

    @Test
    fun `renders html-only message with text-html content type`() {
        val rendered = renderer.render(
            baseInput(
                textBody = null,
                htmlBody = "<p>Hello html only</p>"
            )
        )

        val message = rendered.bytes.toString(Charsets.UTF_8)
        assertTrue(message.contains("Content-Type: text/html"), "expected text/html content type, got:\n$message")
        assertFalse(message.contains("Content-Type: text/plain"))
    }

    @Test
    fun `renders text-only message with text-plain content type`() {
        val rendered = renderer.render(
            baseInput(
                textBody = "Hello text only",
                htmlBody = null
            )
        )

        val message = rendered.bytes.toString(Charsets.UTF_8)
        assertTrue(message.contains("Content-Type: text/plain"), "expected text/plain content type, got:\n$message")
    }

    @Test
    fun `adds dkim signature when signing identity is supplied`() {
        val privateKey = KeyPairGenerator.getInstance("RSA")
            .apply { initialize(1024) }
            .generateKeyPair()
            .private as RSAPrivateKey

        val rendered = renderer.render(
            baseInput(
                dkimIdentity = DkimSigningIdentity(
                    domain = "example.com",
                    selector = "boshi",
                    privateKeyDerBase64 = Base64.getEncoder().encodeToString(privateKey.encoded)
                )
            )
        )

        val message = rendered.bytes.toString(Charsets.UTF_8)
        assertTrue(message.contains("DKIM-Signature:"))
        assertTrue(message.contains("d=example.com"))
        assertTrue(message.contains("s=boshi"))
    }

    private fun baseInput(
        textBody: String? = "Hello",
        htmlBody: String? = null,
        bcc: List<Mailbox> = emptyList(),
        dkimIdentity: DkimSigningIdentity? = null
    ) = RenderEmailInput(
        envelopeFrom = "sender@example.com",
        from = Mailbox(EmailAddress.parse("sender@example.com"), "Sender"),
        to = listOf(Mailbox(EmailAddress.parse("recipient@example.com"), "Recipient")),
        bcc = bcc,
        subject = "Bienvenido ñ",
        textBody = textBody,
        htmlBody = htmlBody,
        messageId = "msg-1",
        messageIdDomain = "mail.example.com",
        dateMillis = 1_000L,
        dkimIdentity = dkimIdentity
    )
}
