package com.ead.boshi.smtp.transport

import com.ead.boshi.application.ports.DeliverEmailCommand
import com.ead.boshi.application.ports.MxResolver
import com.ead.boshi.domain.DeliveryMode
import com.ead.boshi.domain.DeliveryFailureKind
import com.ead.boshi.domain.DeliveryStatus
import com.ead.boshi.domain.EmailAddress
import com.ead.boshi.domain.EmailContent
import com.ead.boshi.domain.EmailMessage
import com.ead.boshi.domain.EmailRecipient
import com.ead.boshi.domain.MessageId
import com.ead.boshi.domain.MxRecord
import com.ead.boshi.domain.SmtpReply
import com.ead.boshi.mail.renderer.MailMessageRenderer
import com.ead.boshi.mail.renderer.RenderEmailInput
import com.ead.boshi.mail.renderer.RenderedEmail
import com.ead.boshi.smtp.transport.client.SmtpProtocolClient
import com.ead.boshi.smtp.transport.client.SmtpSendRequest
import com.ead.boshi.smtp.transport.client.SmtpSendResult
import com.ead.boshi.smtp.transport.config.DkimConfig
import com.ead.boshi.smtp.transport.config.SmtpTransportConfig
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test

class SmtpMailTransportTest {
    private val smtpClient = mockk<SmtpProtocolClient>()
    private val mxResolver = mockk<MxResolver>()
    private val renderer = mockk<MailMessageRenderer>()
    private val message = EmailMessage(
        messageId = MessageId("msg-1"),
        sender = EmailAddress.parse("sender@example.com"),
        content = EmailContent("Subject", "<p>Hello</p>"),
        contentHash = "hash",
        submittedAtMillis = 1L,
        expiresAtMillis = 2L,
        sourceIp = "127.0.0.1"
    )
    private val recipient = EmailRecipient(
        id = 1L,
        messageId = MessageId("msg-1"),
        recipient = EmailAddress.parse("recipient@example.com"),
        status = DeliveryStatus.Queued,
        nextAttemptAtMillis = 1L,
        attemptCount = 0,
        createdAtMillis = 1L,
        updatedAtMillis = 1L
    )

    @Test
    fun `direct mode uses recipient MX record and port 25`() {
        val transport = SmtpMailTransport(
            smtpConfig = SmtpTransportConfig(directPort = 25),
            dkimConfig = DkimConfig(),
            smtpClient = smtpClient,
            mxResolver = mxResolver,
            renderer = renderer
        )
        every { renderer.render(any<RenderEmailInput>()) } returns RenderedEmail("message".toByteArray(), "<msg-1@example.com>", 7, "hash")
        coEvery { mxResolver.resolve("example.com") } returns listOf(
            MxRecord(domain = "example.com", host = "mx.example.com", priority = 10, resolvedAtMillis = 1L, expiresAtMillis = 2L)
        )
        every { smtpClient.send(any<SmtpSendRequest>()) } returns SmtpSendResult(true, SmtpReply(250, "250 OK"), null, null)

        val result = runBlocking { transport.deliver(DeliverEmailCommand(message, recipient, 1)) }

        assertTrue(result.success)
        assertEquals(DeliveryMode.DirectMx, result.mode)
        assertEquals("mx.example.com", result.mxHost)
        assertEquals(25, result.port)
    }

    @Test
    fun `dns failure returns dns failure result`() {
        val transport = SmtpMailTransport(
            smtpConfig = SmtpTransportConfig(directPort = 25),
            dkimConfig = DkimConfig(),
            smtpClient = smtpClient,
            mxResolver = mxResolver,
            renderer = renderer
        )
        coEvery { mxResolver.resolve("example.com") } throws RuntimeException("dns failed")

        val result = runBlocking { transport.deliver(DeliverEmailCommand(message, recipient, 1)) }

        assertEquals(false, result.success)
        assertEquals(DeliveryFailureKind.DnsFailure, result.failureKind)
    }

    @Test
    fun `direct mode tries mx records in priority order until success`() {
        val transport = SmtpMailTransport(
            smtpConfig = SmtpTransportConfig(directPort = 25),
            dkimConfig = DkimConfig(),
            smtpClient = smtpClient,
            mxResolver = mxResolver,
            renderer = renderer
        )
        every { renderer.render(any<RenderEmailInput>()) } returns RenderedEmail("message".toByteArray(), "<msg-1@example.com>", 7, "hash")
        coEvery { mxResolver.resolve("example.com") } returns listOf(
            MxRecord(domain = "example.com", host = "mx1.example.com", priority = 10, resolvedAtMillis = 1L, expiresAtMillis = 2L),
            MxRecord(domain = "example.com", host = "mx2.example.com", priority = 20, resolvedAtMillis = 1L, expiresAtMillis = 2L)
        )
        every { smtpClient.send(match { it.host == "mx1.example.com" }) } returns
            SmtpSendResult(false, SmtpReply(421, "421 later"), DeliveryFailureKind.TemporarySmtpFailure, "421 later")
        every { smtpClient.send(match { it.host == "mx2.example.com" }) } returns
            SmtpSendResult(true, SmtpReply(250, "250 OK"), null, null)

        val result = runBlocking { transport.deliver(DeliverEmailCommand(message, recipient, 1)) }

        assertTrue(result.success)
        assertEquals("mx2.example.com", result.mxHost)
    }

    @Test
    fun `dkim identity is attached when configured and sender domain matches`() {
        val transport = SmtpMailTransport(
            smtpConfig = SmtpTransportConfig(directPort = 25),
            dkimConfig = DkimConfig(
                enabled = true,
                selector = "boshi",
                domain = "example.com",
                privateKeyBase64 = "key"
            ),
            smtpClient = smtpClient,
            mxResolver = mxResolver,
            renderer = renderer
        )
        val captured = slot<RenderEmailInput>()
        every { renderer.render(capture(captured)) } returns RenderedEmail("message".toByteArray(), "<msg-1@example.com>", 7, "hash")
        coEvery { mxResolver.resolve("example.com") } returns listOf(
            MxRecord(domain = "example.com", host = "mx.example.com", priority = 10, resolvedAtMillis = 1L, expiresAtMillis = 2L)
        )
        every { smtpClient.send(any<SmtpSendRequest>()) } returns SmtpSendResult(true, SmtpReply(250, "250 OK"), null, null)

        runBlocking { transport.deliver(DeliverEmailCommand(message, recipient, 1)) }

        val identity = captured.captured.dkimIdentity
        assertNotNull(identity)
        assertEquals("example.com", identity!!.domain)
        assertEquals("boshi", identity.selector)
    }

    @Test
    fun `dkim identity is omitted when sender domain does not match configured domain`() {
        val transport = SmtpMailTransport(
            smtpConfig = SmtpTransportConfig(directPort = 25),
            dkimConfig = DkimConfig(
                enabled = true,
                selector = "boshi",
                domain = "other.com",
                privateKeyBase64 = "key"
            ),
            smtpClient = smtpClient,
            mxResolver = mxResolver,
            renderer = renderer
        )
        val captured = slot<RenderEmailInput>()
        every { renderer.render(capture(captured)) } returns RenderedEmail("message".toByteArray(), "<msg-1@example.com>", 7, "hash")
        coEvery { mxResolver.resolve("example.com") } returns listOf(
            MxRecord(domain = "example.com", host = "mx.example.com", priority = 10, resolvedAtMillis = 1L, expiresAtMillis = 2L)
        )
        every { smtpClient.send(any<SmtpSendRequest>()) } returns SmtpSendResult(true, SmtpReply(250, "250 OK"), null, null)

        runBlocking { transport.deliver(DeliverEmailCommand(message, recipient, 1)) }

        assertNull(captured.captured.dkimIdentity)
    }

    @Test
    fun `dkim identity is omitted when dkim is disabled`() {
        val transport = SmtpMailTransport(
            smtpConfig = SmtpTransportConfig(directPort = 25),
            dkimConfig = DkimConfig(
                enabled = false,
                selector = "boshi",
                domain = "example.com",
                privateKeyBase64 = "key"
            ),
            smtpClient = smtpClient,
            mxResolver = mxResolver,
            renderer = renderer
        )
        val captured = slot<RenderEmailInput>()
        every { renderer.render(capture(captured)) } returns RenderedEmail("message".toByteArray(), "<msg-1@example.com>", 7, "hash")
        coEvery { mxResolver.resolve("example.com") } returns listOf(
            MxRecord(domain = "example.com", host = "mx.example.com", priority = 10, resolvedAtMillis = 1L, expiresAtMillis = 2L)
        )
        every { smtpClient.send(any<SmtpSendRequest>()) } returns SmtpSendResult(true, SmtpReply(250, "250 OK"), null, null)

        runBlocking { transport.deliver(DeliverEmailCommand(message, recipient, 1)) }

        assertNull(captured.captured.dkimIdentity)
    }
}
