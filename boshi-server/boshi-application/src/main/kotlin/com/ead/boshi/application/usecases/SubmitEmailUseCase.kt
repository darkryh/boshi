package com.ead.boshi.application.usecases

import com.ead.boshi.application.config.DeliveryConfig
import com.ead.boshi.application.ports.Clock
import com.ead.boshi.application.ports.EmailMessageRepository
import com.ead.boshi.application.ports.EmailRecipientRepository
import com.ead.boshi.application.ports.EmailTemplateRepository
import com.ead.boshi.application.ports.IdGenerator
import com.ead.boshi.application.ports.SenderIdentityRepository
import com.ead.boshi.domain.BoshiDomainException
import com.ead.boshi.domain.DeliveryStatus
import com.ead.boshi.domain.EmailAddress
import com.ead.boshi.domain.EmailAttachment
import com.ead.boshi.domain.EmailContent
import com.ead.boshi.domain.EmailMessage
import com.ead.boshi.domain.EmailRecipient
import com.ead.boshi.domain.IdempotencyKeyReusedException
import com.ead.boshi.domain.Mailbox
import com.ead.boshi.domain.RecipientKind
import com.ead.boshi.domain.SenderDomainNotVerifiedException
import io.github.darkryh.katalyst.core.component.Service
import java.security.MessageDigest

class SubmitEmailUseCase(
    private val deliveryConfig: DeliveryConfig,
    private val messageRepository: EmailMessageRepository,
    private val recipientRepository: EmailRecipientRepository,
    private val senderIdentityRepository: SenderIdentityRepository,
    private val templateRepository: EmailTemplateRepository,
    private val idGenerator: IdGenerator,
    private val clock: Clock
) : Service {
    suspend fun execute(command: SubmitEmailCommand): SubmitEmailResult = try {
        submitOnce(command)
    } catch (error: Exception) {
        // Two requests with the same idempotency key can race past the lookup; the database's unique
        // index lets only one insert win. Running once more finds the winner and answers like a retry.
        if (command.idempotencyKey == null || error is BoshiDomainException || error is IllegalArgumentException) {
            throw error
        }
        submitOnce(command)
    }

    private suspend fun submitOnce(command: SubmitEmailCommand): SubmitEmailResult = transaction {
        require(command.projectId.isNotBlank()) { "Project ID is required" }
        require((command.content == null) != (command.template == null)) {
            "Exactly one of content or template is required"
        }
        val recipientInputs = command.recipients()
        require(recipientInputs.isNotEmpty()) { "At least one recipient is required" }

        val sender = EmailAddress.parse(command.from)
        if (!senderIdentityRepository.isAuthorized(command.projectId, sender)) {
            throw SenderDomainNotVerifiedException(sender.domain)
        }
        val recipients = recipientInputs.distinctBy { it.kind to it.mailbox.email.lowercase() }
        val resolvedContent = command.resolveContent()
        val content = EmailContent(
            subject = resolvedContent.subject,
            htmlBody = resolvedContent.html.orEmpty(),
            textBody = resolvedContent.text,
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
            resolvedContent.subject +
                resolvedContent.html.orEmpty() +
                resolvedContent.text.orEmpty() +
                command.headers.entries.sortedBy { it.key }.joinToString("") { "${it.key}:${it.value}" } +
                command.attachments.joinToString("") { it.filename + it.contentType + it.contentBase64 }
        )

        val idempotencyHash = command.idempotencyKey?.let { key ->
            sha256(
                listOf(
                    key,
                    contentHash,
                    sender.value.lowercase(),
                    recipients.joinToString(",") { "${it.kind}:${it.mailbox.email.lowercase()}" }
                ).joinToString("\n")
            )
        }
        command.idempotencyKey?.let { key ->
            messageRepository.findByProjectAndIdempotencyKey(command.projectId, key)?.let { existing ->
                if (existing.idempotencyHash != idempotencyHash) throw IdempotencyKeyReusedException(key)
                return@transaction SubmitEmailResult(
                    messageId = existing.messageId.value,
                    status = DeliveryStatus.Queued.name,
                    recipients = recipientRepository.findByProjectAndMessageId(command.projectId, existing.messageId).size
                )
            }
        }

        val message = messageRepository.save(
            EmailMessage(
                projectId = command.projectId,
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
                idempotencyHash = idempotencyHash,
                templateKey = resolvedContent.templateKey,
                templateVersion = resolvedContent.templateVersion,
                tagsJson = command.tagsJson,
                metadataJson = command.metadataJson
            )
        )

        recipientRepository.saveAll(
            recipients.mapIndexed { index, input ->
                EmailRecipient(
                    projectId = command.projectId,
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

    private fun SubmitEmailCommand.resolveContent(): ResolvedContent {
        content?.let {
            return ResolvedContent(
                subject = it.subject,
                html = it.html,
                text = it.text
            )
        }
        val templateCommand = requireNotNull(template)
        val version = templateRepository.findActiveVersion(projectId, templateCommand.key)
            ?: throw IllegalArgumentException("Active template not found: ${templateCommand.key}")
        return ResolvedContent(
            subject = TemplateVariableRenderer.renderText(
                version.subjectTemplate,
                templateCommand.variables,
                "subject"
            ).orEmpty(),
            html = TemplateVariableRenderer.renderHtml(
                version.htmlTemplate,
                templateCommand.variables,
                "html"
            ),
            text = TemplateVariableRenderer.renderText(
                version.textTemplate,
                templateCommand.variables,
                "text"
            ),
            templateKey = version.templateKey,
            templateVersion = version.version
        )
    }

    private fun MailboxCommand.toMailbox(): Mailbox =
        Mailbox(EmailAddress.parse(email), name)

    private fun sha256(content: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        return digest.digest(content.toByteArray()).joinToString("") { "%02x".format(it) }
    }

    private fun Int.daysToMillis(): Long = this.toLong() * 24L * 60L * 60L * 1000L

    private data class ResolvedContent(
        val subject: String,
        val html: String?,
        val text: String?,
        val templateKey: String? = null,
        val templateVersion: Int? = null
    )
}
