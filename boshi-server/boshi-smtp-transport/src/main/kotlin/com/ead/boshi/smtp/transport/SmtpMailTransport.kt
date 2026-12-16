package com.ead.boshi.smtp.transport

import com.ead.boshi.application.ports.DeliverEmailCommand
import com.ead.boshi.application.ports.DeliveryTransportResult
import com.ead.boshi.application.ports.MailTransport
import com.ead.boshi.application.ports.MxResolver
import com.ead.boshi.domain.Mailbox
import com.ead.boshi.domain.RecipientKind
import com.ead.boshi.mail.renderer.DkimSigningIdentity
import com.ead.boshi.mail.renderer.MailMessageRenderer
import com.ead.boshi.mail.renderer.RenderEmailInput
import com.ead.boshi.domain.DeliveryFailureKind
import com.ead.boshi.domain.DeliveryMode
import com.ead.boshi.domain.EmailAddress
import com.ead.boshi.smtp.transport.client.SmtpProtocolClient
import com.ead.boshi.smtp.transport.client.SmtpSendRequest
import com.ead.boshi.smtp.transport.client.SmtpSendResult
import com.ead.boshi.smtp.transport.config.DkimConfig
import com.ead.boshi.smtp.transport.config.SmtpTransportConfig
import com.ead.boshi.smtp.transport.config.TlsMode
import io.github.darkryh.katalyst.core.component.Component

class SmtpMailTransport(
    private val smtpConfig: SmtpTransportConfig,
    private val dkimConfig: DkimConfig,
    private val smtpClient: SmtpProtocolClient,
    private val mxResolver: MxResolver,
    private val renderer: MailMessageRenderer
) : MailTransport, Component {
    override suspend fun deliver(command: DeliverEmailCommand): DeliveryTransportResult = deliverViaDirectMx(command)

    private suspend fun deliverViaDirectMx(command: DeliverEmailCommand): DeliveryTransportResult {
        if (Outbound.sink) {
            return smtpClient.send(command.toSmtpRequest("127.0.0.1", Outbound.port, TlsMode.None, "", ""))
                .toTransportResult(DeliveryMode.DirectMx, "127.0.0.1", 0, Outbound.port)
        }
        val records = runCatching { mxResolver.resolve(command.recipient.recipient.domain) }
            .getOrElse {
                return DeliveryTransportResult(
                    mode = DeliveryMode.DirectMx,
                    success = false,
                    failureKind = DeliveryFailureKind.DnsFailure,
                    errorMessage = it.message
                )
            }

        if (records.isEmpty()) {
            return DeliveryTransportResult(
                mode = DeliveryMode.DirectMx,
                success = false,
                failureKind = DeliveryFailureKind.DnsFailure,
                errorMessage = "No MX records found"
            )
        }

        var last: DeliveryTransportResult? = null
        for (record in records) {
            val result = smtpClient.send(command.toSmtpRequest(
                host = record.host,
                port = smtpConfig.direct.port,
                tlsMode = if (smtpConfig.direct.requireStartTls) TlsMode.StartTls else TlsMode.None,
                username = "",
                password = ""
            )).toTransportResult(
                mode = DeliveryMode.DirectMx,
                mxHost = record.host,
                mxPriority = record.priority,
                port = smtpConfig.direct.port
            )
            if (result.success) return result
            last = result
        }
        return last ?: DeliveryTransportResult(DeliveryMode.DirectMx, false, DeliveryFailureKind.Unknown, "No delivery attempted")
    }

    private fun DeliverEmailCommand.toSmtpRequest(
        host: String,
        port: Int,
        tlsMode: TlsMode,
        username: String,
        password: String
    ): SmtpSendRequest = SmtpSendRequest(
        host = host,
        port = port,
        tlsMode = tlsMode,
        username = username,
        password = password,
        sender = message.sender.value,
        recipient = recipient.recipient.value,
        subject = message.content.subject,
        htmlBody = message.content.htmlBody,
        textBody = message.content.textBody,
        messageId = message.messageId.value,
        mimeData = renderer.render(
            RenderEmailInput(
                envelopeFrom = message.envelopeFrom.value,
                from = Mailbox(message.sender, message.senderName),
                to = if (recipient.kind == RecipientKind.To) listOf(Mailbox(recipient.recipient, recipient.recipientName)) else emptyList(),
                cc = if (recipient.kind == RecipientKind.Cc) listOf(Mailbox(recipient.recipient, recipient.recipientName)) else emptyList(),
                bcc = if (recipient.kind == RecipientKind.Bcc) listOf(Mailbox(recipient.recipient, recipient.recipientName)) else emptyList(),
                replyTo = message.content.replyTo,
                subject = message.content.subject,
                textBody = message.content.textBody,
                htmlBody = message.content.htmlBody,
                attachments = message.content.attachments,
                customHeaders = message.content.customHeaders,
                messageId = message.messageId.value,
                messageIdDomain = smtpConfig.localHostname,
                dateMillis = System.currentTimeMillis(),
                dkimIdentity = dkimIdentityFor(message.sender)
            )
        ).bytes
    )

    private fun dkimIdentityFor(sender: EmailAddress): DkimSigningIdentity? {
        if (!dkimConfig.isConfigured) return null
        if (!sender.domain.equals(dkimConfig.domain, ignoreCase = true)) return null
        return DkimSigningIdentity(
            domain = dkimConfig.domain,
            selector = dkimConfig.selector,
            privateKeyDerBase64 = dkimConfig.privateKeyBase64
        )
    }

    private fun SmtpSendResult.toTransportResult(
        mode: DeliveryMode,
        mxHost: String?,
        mxPriority: Int?,
        port: Int?
    ): DeliveryTransportResult = DeliveryTransportResult(
        mode = mode,
        success = success,
        failureKind = failureKind,
        errorMessage = errorMessage,
        smtpReply = reply,
        mxHost = mxHost,
        mxPriority = mxPriority,
        port = port
    )
}
