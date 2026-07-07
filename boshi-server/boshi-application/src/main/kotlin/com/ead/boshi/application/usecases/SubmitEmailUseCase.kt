package com.ead.boshi.application.usecases

import com.ead.boshi.application.config.DeliveryConfig
import com.ead.boshi.application.ports.Clock
import com.ead.boshi.application.ports.EmailMessageRepository
import com.ead.boshi.application.ports.EmailRecipientRepository
import com.ead.boshi.application.ports.IdGenerator
import com.ead.boshi.domain.DeliveryStatus
import com.ead.boshi.domain.EmailAddress
import com.ead.boshi.domain.EmailAttachment
import com.ead.boshi.domain.EmailContent
import com.ead.boshi.domain.EmailMessage
import com.ead.boshi.domain.EmailRecipient
import com.ead.boshi.domain.Mailbox
import com.ead.boshi.domain.RecipientKind
import io.github.darkryh.katalyst.core.component.Service
import java.security.MessageDigest

class SubmitEmailUseCase(
    private val deliveryConfig: DeliveryConfig,
    private val messageRepository: EmailMessageRepository,
    private val recipientRepository: EmailRecipientRepository,
    private val idGenerator: IdGenerator,
    private val clock: Clock
) : Service {
    suspend fun execute(command: SubmitEmailCommand): SubmitEmailResult = transactionManager.transaction {
        val recipientInputs = command.recipients()
        require(recipientInputs.isNotEmpty()) { "At least one recipient is required" }

        val sender = EmailAddress.parse(command.from)
        val recipients = recipientInputs.distinctBy { it.kind to it.mailbox.email.lowercase() }
        val content = EmailContent(
            subject = command.subject,
            htmlBody = command.html.orEmpty(),
            textBody = command.text,
            fromName = command.fromName,
            replyTo = command.replyTo.map { it.toMailbox() },
            customHeaders = command.headers,
            attachments = command.attachments.map {
                EmailAttachment(
                    filename = it.filename,
                    contentType = it.contentType,
                    contentBase64 = it.contentBase64,
                    contentId = it.contentId,
                    inline = it.inline
                )
            }
        )
        val now = clock.nowMillis()
        val messageId = idGenerator.nextMessageId()
        val contentHash = sha256(
            command.subject +
                command.html.orEmpty() +
                command.text.orEmpty() +
                command.headers.entries.sortedBy { it.key }.joinToString("") { "${it.key}:${it.value}" } +
                command.attachments.joinToString("") { it.filename + it.contentType + it.contentBase64 }
        )

        val message = messageRepository.save(
            EmailMessage(
                messageId = messageId,
                sender = sender,
                content = content,
                contentHash = contentHash,
                submittedAtMillis = now,
                expiresAtMillis = now + deliveryConfig.retentionPolicy.messageBodyDays.daysToMillis(),
                sourceIp = command.sourceIp,
                senderName = command.fromName,
                envelopeFrom = sender,
                idempotencyKey = command.idempotencyKey,
                idempotencyHash = command.idempotencyKey?.let { sha256(it + contentHash) },
                tagsJson = command.tagsJson,
                metadataJson = command.metadataJson
            )
        )

        recipientRepository.saveAll(
            recipients.mapIndexed { index, input ->
                EmailRecipient(
                    recipientId = "${message.messageId.value}-${index + 1}",
                    messageId = message.messageId,
                    recipient = EmailAddress.parse(input.mailbox.email),
                    recipientName = input.mailbox.name,
                    kind = input.kind,
                    status = DeliveryStatus.Queued,
                    nextAttemptAtMillis = now,
                    attemptCount = 0,
                    createdAtMillis = now,
                    updatedAtMillis = now
                )
            }
        )

        SubmitEmailResult(
            messageId = message.messageId.value,
            status = DeliveryStatus.Queued.name,
            recipients = recipients.size
        )
    }

    private data class RecipientInput(
        val mailbox: MailboxCommand,
        val kind: RecipientKind
    )

    private fun SubmitEmailCommand.recipients(): List<RecipientInput> {
        val toInputs = toMailboxes.ifEmpty { to.map { MailboxCommand(it) } }
        return toInputs.map { RecipientInput(it, RecipientKind.To) } +
            cc.map { RecipientInput(it, RecipientKind.Cc) } +
            bcc.map { RecipientInput(it, RecipientKind.Bcc) }
    }

    private fun MailboxCommand.toMailbox(): Mailbox =
        Mailbox(EmailAddress.parse(email), name)

    private fun sha256(content: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        return digest.digest(content.toByteArray()).joinToString("") { "%02x".format(it) }
    }

    private fun Int.daysToMillis(): Long = this.toLong() * 24L * 60L * 60L * 1000L
}
