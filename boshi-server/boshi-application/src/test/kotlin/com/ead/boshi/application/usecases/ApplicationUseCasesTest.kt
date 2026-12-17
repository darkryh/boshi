package com.ead.boshi.application.usecases

import com.ead.boshi.application.ports.Clock
import com.ead.boshi.application.ports.DeliverEmailCommand
import com.ead.boshi.application.ports.DeliveryAttemptRepository
import com.ead.boshi.application.ports.DeliveryTransportResult
import com.ead.boshi.application.ports.DomainDeliveryStateRepository
import com.ead.boshi.application.ports.EmailMessageRepository
import com.ead.boshi.application.ports.EmailRecipientRepository
import com.ead.boshi.application.ports.EmailTemplateRepository
import com.ead.boshi.application.ports.IdGenerator
import com.ead.boshi.application.ports.MailTransport
import com.ead.boshi.application.ports.MxRecordRepository
import com.ead.boshi.application.ports.ProjectApiKeyRepository
import com.ead.boshi.application.ports.ProjectRepository
import com.ead.boshi.application.ports.SenderIdentityRepository
import com.ead.boshi.application.ports.SuppressionRepository
import com.ead.boshi.domain.ApiKeyStatus
import com.ead.boshi.domain.DeliveryAttempt
import com.ead.boshi.domain.DeliveryFailureKind
import com.ead.boshi.domain.DeliveryMode
import com.ead.boshi.domain.DeliveryStatus
import com.ead.boshi.domain.DomainDeliveryState
import com.ead.boshi.domain.DomainDeliveryStatus
import com.ead.boshi.domain.EmailAddress
import com.ead.boshi.domain.EmailMessage
import com.ead.boshi.domain.EmailRecipient
import com.ead.boshi.domain.EmailTemplate
import com.ead.boshi.domain.EmailTemplateVersion
import com.ead.boshi.domain.MessageId
import com.ead.boshi.domain.MessageNotFoundException
import com.ead.boshi.domain.MxRecord
import com.ead.boshi.domain.Project
import com.ead.boshi.domain.ProjectApiKey
import com.ead.boshi.domain.SenderIdentity
import com.ead.boshi.domain.SenderIdentityStatus
import com.ead.boshi.domain.SenderDomainNotVerifiedException
import com.ead.boshi.domain.SmtpReply
import com.ead.boshi.domain.SuppressionEntry
import com.ead.boshi.domain.SuppressionReason
import com.ead.boshi.domain.TemplateVersionStatus
import io.github.darkryh.katalyst.core.component.Component
import io.github.darkryh.katalyst.testing.core.KatalystTestEnvironment
import io.github.darkryh.katalyst.testing.core.inMemoryDatabaseConfig
import io.github.darkryh.katalyst.testing.core.katalystTestEnvironment
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class ApplicationUseCasesTest {
    private lateinit var env: KatalystTestEnvironment
    private lateinit var messages: FakeEmailMessageRepository
    private lateinit var recipients: FakeEmailRecipientRepository
    private lateinit var suppressions: FakeSuppressionRepository
    private lateinit var domainStates: FakeDomainDeliveryStateRepository
    private lateinit var attempts: FakeDeliveryAttemptRepository
    private lateinit var senderIdentities: FakeSenderIdentityRepository
    private lateinit var templates: FakeEmailTemplateRepository
    private lateinit var transport: FakeMailTransport
    private lateinit var clock: FakeClock

    @BeforeEach
    fun setUp() {
        env = katalystTestEnvironment {
            database(inMemoryDatabaseConfig())
            scan("com.ead.boshi.application.usecases", "com.ead.boshi.application.config")
            scan("com.ead.boshi.application.usecases")
            config(mapOf(
                "boshi.delivery.maxAttempts" to 3,
                "boshi.delivery.initialRetryDelaySeconds" to 10,
                "boshi.delivery.maxRetryDelaySeconds" to 100,
                "boshi.delivery.perDomainTemporaryFailureThreshold" to 2,
                "boshi.delivery.perDomainTemporaryFailurePauseSeconds" to 60,
                "boshi.retention.messageBodyDays" to 3,
                "boshi.retention.deliveryAttemptDays" to 7,
                "boshi.retention.terminalRecipientDays" to 5
            ))
        }
        messages = env.get()
        recipients = env.get()
        suppressions = env.get()
        domainStates = env.get()
        attempts = env.get()
        senderIdentities = env.get()
        templates = env.get()
        transport = env.get()
        clock = env.get()
        messages.reset()
        recipients.reset()
        suppressions.reset()
        domainStates.reset()
        attempts.reset()
        senderIdentities.reset()
        templates.reset()
        transport.reset()
        clock.now = 1_000L
    }

    @AfterEach
    fun tearDown() {
        env.close()
    }

    @Test
    fun `submit creates message and deduplicated recipients using configured retention`() = runBlocking {
        val result = env.get<SubmitEmailUseCase>().execute(
            SubmitEmailCommand(
                from = "sender@example.com",
                to = listOf("a@example.com", "a@example.com", "b@example.com"),
                content = EmailContentCommand(
                    subject = "Hello",
                    html = "<p>Hello</p>"
                ),
                sourceIp = "127.0.0.1"
            )
        )

        assertEquals("test-message-1", result.messageId)
        assertEquals(2, result.recipients)
        assertEquals(1, messages.items.size)
        assertEquals(2, recipients.items.size)
        assertEquals(clock.now + 3L * 24L * 60L * 60L * 1000L, messages.items.single().expiresAtMillis)
    }

    @Test
    fun `submit renders template variables before storing message`() = runBlocking {
        val result = env.get<SubmitEmailUseCase>().execute(
            SubmitEmailCommand(
                from = "sender@example.com",
                to = listOf("recipient@example.com"),
                template = TemplateEmailCommand(
                    key = "auth.verify-email",
                    variables = mapOf(
                        "name" to "Ada <Lovelace>",
                        "verificationUrl" to "https://app.example/verify?token=a&next=/home"
                    )
                ),
                sourceIp = "127.0.0.1"
            )
        )

        assertEquals("test-message-1", result.messageId)
        val content = messages.items.single().content
        assertEquals("Verify your email, Ada <Lovelace>", content.subject)
        assertEquals(
            "<a href=\"https://app.example/verify?token=a&amp;next=/home\">Verify Ada &lt;Lovelace&gt;</a>",
            content.htmlBody
        )
        assertEquals("Verify: https://app.example/verify?token=a&next=/home", content.textBody)
    }

    @Test
    fun `submit rejects missing template variables`() = runBlocking {
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking {
                env.get<SubmitEmailUseCase>().execute(
                    SubmitEmailCommand(
                        from = "sender@example.com",
                        to = listOf("recipient@example.com"),
                        template = TemplateEmailCommand(
                            key = "auth.broken-email",
                            variables = mapOf("name" to "Ada")
                        ),
                        sourceIp = "127.0.0.1"
                    )
                )
            }
        }
    }

    @Test
    fun `submit rejects sender domains that are not verified for project`() = runBlocking {
        assertThrows(SenderDomainNotVerifiedException::class.java) {
            runBlocking {
                env.get<SubmitEmailUseCase>().execute(
                    SubmitEmailCommand(
                        from = "sender@unverified.example",
                        to = listOf("recipient@example.com"),
                        content = EmailContentCommand(
                            subject = "Hello",
                            html = "<p>Hello</p>"
                        ),
                        sourceIp = "127.0.0.1"
                    )
                )
            }
        }
    }

    @Test
    fun `status returns missing message as not found`() = runBlocking {
        assertThrows(MessageNotFoundException::class.java) {
            runBlocking { env.get<GetEmailStatusUseCase>().execute("missing") }
        }
    }

    @Test
    fun `queued delivery success marks recipient delivered and writes attempt`() = runBlocking {
        seedQueuedRecipient()
        transport.next = DeliveryTransportResult(
            mode = DeliveryMode.DirectMx,
            success = true,
            smtpReply = SmtpReply(250, "250 OK"),
            mxHost = "mx.example.com",
            mxPriority = 10,
            port = 25
        )

        val result = env.get<ProcessQueuedDeliveriesUseCase>().execute()

        assertEquals(1, result.delivered)
        assertEquals(DeliveryStatus.Delivered, recipients.items.single().status)
        assertEquals(1, attempts.items.size)
        assertEquals(1L, attempts.items.single().recipientId)
    }

    @Test
    fun `temporary delivery failure schedules retry`() = runBlocking {
        seedQueuedRecipient()
        transport.next = DeliveryTransportResult(
            mode = DeliveryMode.DirectMx,
            success = false,
            failureKind = DeliveryFailureKind.TemporarySmtpFailure,
            errorMessage = "421 later"
        )

        val result = env.get<ProcessQueuedDeliveriesUseCase>().execute()

        assertEquals(1, result.temporaryFailed)
        val recipient = recipients.items.single()
        assertEquals(DeliveryStatus.TemporarilyFailed, recipient.status)
        assertEquals(clock.now + 10_000L, recipient.nextAttemptAtMillis)
    }

    @Test
    fun `permanent delivery failure terminates recipient`() = runBlocking {
        seedQueuedRecipient()
        transport.next = DeliveryTransportResult(
            mode = DeliveryMode.DirectMx,
            success = false,
            failureKind = DeliveryFailureKind.PermanentSmtpFailure,
            errorMessage = "550 no user"
        )

        val result = env.get<ProcessQueuedDeliveriesUseCase>().execute()

        assertEquals(1, result.permanentFailed)
        assertEquals(DeliveryStatus.PermanentlyFailed, recipients.items.single().status)
        assertEquals(null, recipients.items.single().nextAttemptAtMillis)
    }

    @Test
    fun `suppressed recipient is permanently failed without calling transport`() = runBlocking {
        seedQueuedRecipient()
        suppressions.items += SuppressionEntry(
            email = EmailAddress.parse("recipient@example.com"),
            reason = SuppressionReason.Complaint,
            source = "test",
            createdAtMillis = clock.now
        )

        val result = env.get<ProcessQueuedDeliveriesUseCase>().execute()

        assertEquals(1, result.permanentFailed)
        assertEquals(0, transport.calls.size)
        assertEquals(DeliveryFailureKind.Suppressed, recipients.items.single().lastErrorKind)
        assertEquals(DeliveryStatus.PermanentlyFailed, recipients.items.single().status)
    }

    @Test
    fun `paused domain is retried at pause expiry without calling transport`() = runBlocking {
        seedQueuedRecipient()
        domainStates.items += DomainDeliveryState(
            domain = "example.com",
            status = DomainDeliveryStatus.Paused,
            consecutiveTemporaryFailures = 2,
            pausedUntilMillis = 90_000L,
            updatedAtMillis = clock.now
        )

        val result = env.get<ProcessQueuedDeliveriesUseCase>().execute()

        assertEquals(1, result.temporaryFailed)
        assertEquals(0, transport.calls.size)
        assertEquals(DeliveryFailureKind.DomainThrottled, recipients.items.single().lastErrorKind)
        assertEquals(90_000L, recipients.items.single().nextAttemptAtMillis)
    }

    @Test
    fun `repeated temporary failures pause recipient domain`() = runBlocking {
        seedQueuedRecipient()
        transport.next = DeliveryTransportResult(
            mode = DeliveryMode.DirectMx,
            success = false,
            failureKind = DeliveryFailureKind.TemporarySmtpFailure,
            errorMessage = "421 later"
        )
        domainStates.items += DomainDeliveryState(
            domain = "example.com",
            consecutiveTemporaryFailures = 1,
            updatedAtMillis = clock.now
        )

        env.get<ProcessQueuedDeliveriesUseCase>().execute()

        val state = domainStates.items.single()
        assertEquals(DomainDeliveryStatus.Paused, state.status)
        assertEquals(clock.now + 60_000L, state.pausedUntilMillis)
    }

    @Test
    fun `recipient without persisted id fails fast`() = runBlocking {
        seedQueuedRecipient(id = null)

        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { env.get<ProcessQueuedDeliveriesUseCase>().execute() }
        }
    }

    @Test
    fun `cleanup calls every repository cleanup`() = runBlocking {
        val result = env.get<CleanupExpiredDataUseCase>().execute()

        assertEquals(1, result.expiredMessages)
        assertEquals(2, result.expiredAttempts)
        assertEquals(3, result.expiredTerminalRecipients)
        assertEquals(4, result.expiredMxRecords)
        assertTrue(messages.lastDeleteBefore < clock.now)
    }

    private fun seedQueuedRecipient(id: Long? = 1L) {
        messages.items += sampleMessage()
        recipients.items += EmailRecipient(
            id = id,
            messageId = MessageId("msg-1"),
            recipient = com.ead.boshi.domain.EmailAddress.parse("recipient@example.com"),
            status = DeliveryStatus.Queued,
            nextAttemptAtMillis = clock.now,
            attemptCount = 0,
            createdAtMillis = clock.now,
            updatedAtMillis = clock.now
        )
    }

    private fun sampleMessage() = EmailMessage(
        id = 1L,
        messageId = MessageId("msg-1"),
        sender = com.ead.boshi.domain.EmailAddress.parse("sender@example.com"),
        content = com.ead.boshi.domain.EmailContent("Hello", "<p>Hello</p>"),
        contentHash = "hash",
        submittedAtMillis = clock.now,
        expiresAtMillis = clock.now + 10_000L,
        sourceIp = "127.0.0.1"
    )
}

class FakeClock : Clock, Component {
    var now: Long = 1_000L
    override fun nowMillis(): Long = now
}

class FakeIdGenerator : IdGenerator, Component {
    private var counter = 0
    override fun nextMessageId(): MessageId {
        counter += 1
        return MessageId("test-message-$counter")
    }
}

class FakeProjectRepository : ProjectRepository, Component {
    val items = mutableListOf<Project>()
    override fun save(project: Project): Project {
        val saved = project.copy(id = project.id ?: (items.size + 1).toLong())
        items.removeAll { it.projectId == saved.projectId }
        items += saved
        return saved
    }
    override fun findByProjectId(projectId: String): Project? = items.firstOrNull { it.projectId == projectId }
    override fun findByProjectKey(projectKey: String): Project? = items.firstOrNull { it.projectKey == projectKey }
    override fun countActive(): Long = items.count { it.status == com.ead.boshi.domain.ProjectStatus.Active }.toLong()
}

class FakeProjectApiKeyRepository : ProjectApiKeyRepository, Component {
    val items = mutableListOf<ProjectApiKey>()
    override fun save(apiKey: ProjectApiKey): ProjectApiKey {
        val saved = apiKey.copy(id = apiKey.id ?: (items.size + 1).toLong())
        items.removeAll { it.keyHash == saved.keyHash }
        items += saved
        return saved
    }
    override fun findActiveByHash(keyHash: String): ProjectApiKey? =
        items.firstOrNull { it.keyHash == keyHash && it.status == ApiKeyStatus.Active }
    override fun countActive(): Long = items.count { it.status == ApiKeyStatus.Active }.toLong()
}

class FakeEmailMessageRepository : EmailMessageRepository, Component {
    val items = mutableListOf<EmailMessage>()
    var lastDeleteBefore: Long = 0
    fun reset() {
        items.clear()
        lastDeleteBefore = 0
    }
    override fun save(message: EmailMessage): EmailMessage {
        val saved = message.copy(id = message.id ?: (items.size + 1).toLong())
        items.removeAll { it.messageId == saved.messageId }
        items += saved
        return saved
    }
    override fun findByMessageId(messageId: MessageId): EmailMessage? = items.firstOrNull { it.messageId == messageId }
    override fun findByProjectAndMessageId(projectId: String, messageId: MessageId): EmailMessage? =
        items.firstOrNull { it.projectId == projectId && it.messageId == messageId }
    override fun findByProjectAndIdempotencyKey(projectId: String, idempotencyKey: String): EmailMessage? =
        items.firstOrNull { it.projectId == projectId && it.idempotencyKey == idempotencyKey }
    override fun findAll(page: Int, limit: Int): List<EmailMessage> = items.drop((page - 1) * limit).take(limit)
    override fun findAllByProject(projectId: String, page: Int, limit: Int): List<EmailMessage> =
        items.filter { it.projectId == projectId }.drop((page - 1) * limit).take(limit)
    override fun countMessages(): Long = items.size.toLong()
    override fun countMessagesByProject(projectId: String): Long = items.count { it.projectId == projectId }.toLong()
    override fun deleteExpiredBefore(beforeMillis: Long): Long {
        lastDeleteBefore = beforeMillis
        return 1
    }
}

class FakeEmailRecipientRepository : EmailRecipientRepository, Component {
    val items = mutableListOf<EmailRecipient>()
    fun reset() = items.clear()
    override fun save(recipient: EmailRecipient): EmailRecipient {
        val saved = recipient.copy(id = recipient.id ?: (items.size + 1).toLong())
        items.removeAll { it.id == saved.id }
        items += saved
        return saved
    }
    override fun saveAll(recipients: List<EmailRecipient>): List<EmailRecipient> = recipients.map(::save)
    override fun findByMessageId(messageId: MessageId): List<EmailRecipient> = items.filter { it.messageId == messageId }
    override fun findByProjectAndMessageId(projectId: String, messageId: MessageId): List<EmailRecipient> =
        items.filter { it.projectId == projectId && it.messageId == messageId }
    override fun findByMessageIds(messageIds: List<MessageId>): List<EmailRecipient> = items.filter { it.messageId in messageIds }
    override fun findByProjectAndMessageIds(projectId: String, messageIds: List<MessageId>): List<EmailRecipient> =
        items.filter { it.projectId == projectId && it.messageId in messageIds }
    override fun findQueuedDue(nowMillis: Long, limit: Int): List<EmailRecipient> =
        items.filter { it.status == DeliveryStatus.Queued && (it.nextAttemptAtMillis ?: Long.MAX_VALUE) <= nowMillis }.take(limit)
    override fun findRetryDue(nowMillis: Long, limit: Int): List<EmailRecipient> =
        items.filter { it.status == DeliveryStatus.TemporarilyFailed && (it.nextAttemptAtMillis ?: Long.MAX_VALUE) <= nowMillis }.take(limit)
    override fun claimQueuedDue(nowMillis: Long, limit: Int, owner: String, leaseMillis: Long): List<EmailRecipient> =
        findQueuedDue(nowMillis, limit).map {
            save(it.copy(status = DeliveryStatus.Delivering, leaseOwner = owner, leaseExpiresAtMillis = nowMillis + leaseMillis))
        }
    override fun claimRetryDue(nowMillis: Long, limit: Int, owner: String, leaseMillis: Long): List<EmailRecipient> =
        findRetryDue(nowMillis, limit).map {
            save(it.copy(status = DeliveryStatus.Delivering, leaseOwner = owner, leaseExpiresAtMillis = nowMillis + leaseMillis))
        }
    override fun releaseExpiredLeases(nowMillis: Long): Int {
        val expired = items.filter { it.status == DeliveryStatus.Delivering && (it.leaseExpiresAtMillis ?: Long.MAX_VALUE) <= nowMillis }
        expired.forEach {
            save(it.copy(status = DeliveryStatus.Queued, leaseOwner = null, leaseExpiresAtMillis = null, nextAttemptAtMillis = nowMillis))
        }
        return expired.size
    }
    override fun countByStatus(status: DeliveryStatus): Long = items.count { it.status == status }.toLong()
    override fun countByProjectAndStatus(projectId: String, status: DeliveryStatus): Long =
        items.count { it.projectId == projectId && it.status == status }.toLong()
    override fun deleteTerminalBefore(beforeMillis: Long): Long = 3
}

class FakeSuppressionRepository : SuppressionRepository, Component {
    val items = mutableListOf<SuppressionEntry>()
    fun reset() = items.clear()
    override fun save(entry: SuppressionEntry): SuppressionEntry {
        val saved = entry.copy(id = entry.id ?: (items.size + 1).toLong())
        items.removeAll { it.id == saved.id }
        items += saved
        return saved
    }
    override fun findActiveByEmail(email: EmailAddress, nowMillis: Long): SuppressionEntry? =
        items.filter { it.email == email && it.isActive(nowMillis) }.maxByOrNull { it.createdAtMillis }
    override fun findActiveByProjectAndEmail(projectId: String, email: EmailAddress, nowMillis: Long): SuppressionEntry? =
        items.filter { it.projectId == projectId && it.email == email && it.isActive(nowMillis) }
            .maxByOrNull { it.createdAtMillis }
}

class FakeDomainDeliveryStateRepository : DomainDeliveryStateRepository, Component {
    val items = mutableListOf<DomainDeliveryState>()
    fun reset() = items.clear()
    override fun save(state: DomainDeliveryState): DomainDeliveryState {
        val saved = state.copy(id = state.id ?: items.firstOrNull { it.domain == state.domain }?.id ?: (items.size + 1).toLong())
        items.removeAll { it.id == saved.id || it.domain == saved.domain }
        items += saved
        return saved
    }
    override fun findByDomain(domain: String): DomainDeliveryState? = items.firstOrNull { it.domain == domain.lowercase() }
    override fun findByProjectAndDomain(projectId: String, domain: String): DomainDeliveryState? =
        items.firstOrNull { it.projectId == projectId && it.domain == domain.lowercase() }
}

class FakeSenderIdentityRepository : SenderIdentityRepository, Component {
    val items = mutableListOf<SenderIdentity>()
    fun reset() {
        items.clear()
        items += SenderIdentity(
            projectId = "default",
            domain = "example.com",
            status = SenderIdentityStatus.Active,
            createdAtMillis = 1_000L,
            updatedAtMillis = 1_000L
        )
    }
    override fun save(identity: SenderIdentity): SenderIdentity {
        val saved = identity.copy(id = identity.id ?: (items.size + 1).toLong())
        items.removeAll { it.id == saved.id }
        items += saved
        return saved
    }
    override fun findByProjectAndIdentity(projectId: String, domain: String, email: String?): SenderIdentity? =
        items.firstOrNull {
            it.projectId == projectId &&
                it.domain == domain.lowercase() &&
                it.email?.value == email
        }
    override fun findActiveByProject(projectId: String): List<SenderIdentity> =
        items.filter { it.projectId == projectId && it.status == SenderIdentityStatus.Active }
}

class FakeEmailTemplateRepository : EmailTemplateRepository, Component {
    val templates = mutableListOf<EmailTemplate>()
    val versions = mutableListOf<EmailTemplateVersion>()
    fun reset() {
        templates.clear()
        versions.clear()
        val verify = saveTemplate(
            EmailTemplate(
                projectId = "default",
                templateKey = "auth.verify-email",
                name = "Verify email",
                createdAtMillis = 1_000L,
                updatedAtMillis = 1_000L
            )
        )
        saveVersion(
            EmailTemplateVersion(
                projectId = "default",
                templateId = requireNotNull(verify.id),
                templateKey = verify.templateKey,
                version = 1,
                status = TemplateVersionStatus.Active,
                subjectTemplate = "Verify your email, {{ name }}",
                htmlTemplate = "<a href=\"{{verificationUrl}}\">Verify {{name}}</a>",
                textTemplate = "Verify: {{verificationUrl}}",
                createdAtMillis = 1_000L,
                activatedAtMillis = 1_000L
            )
        )
        val broken = saveTemplate(
            EmailTemplate(
                projectId = "default",
                templateKey = "auth.broken-email",
                name = "Broken email",
                createdAtMillis = 1_000L,
                updatedAtMillis = 1_000L
            )
        )
        saveVersion(
            EmailTemplateVersion(
                projectId = "default",
                templateId = requireNotNull(broken.id),
                templateKey = broken.templateKey,
                version = 1,
                status = TemplateVersionStatus.Active,
                subjectTemplate = "Hello {{name}}",
                htmlTemplate = "<p>{{missing}}</p>",
                createdAtMillis = 1_000L,
                activatedAtMillis = 1_000L
            )
        )
    }
    override fun saveTemplate(template: EmailTemplate): EmailTemplate {
        val saved = template.copy(id = template.id ?: (templates.size + 1).toLong())
        templates.removeAll { it.id == saved.id }
        templates += saved
        return saved
    }
    override fun saveVersion(version: EmailTemplateVersion): EmailTemplateVersion {
        val saved = version.copy(id = version.id ?: (versions.size + 1).toLong())
        versions.removeAll { it.id == saved.id }
        versions += saved
        return saved
    }
    override fun findByProjectAndKey(projectId: String, templateKey: String): EmailTemplate? =
        templates.firstOrNull { it.projectId == projectId && it.templateKey == templateKey }
    override fun findActiveVersion(projectId: String, templateKey: String): EmailTemplateVersion? =
        versions.firstOrNull {
            it.projectId == projectId &&
                it.templateKey == templateKey &&
                it.status == TemplateVersionStatus.Active
        }
}

class FakeDeliveryAttemptRepository : DeliveryAttemptRepository, Component {
    val items = mutableListOf<DeliveryAttempt>()
    fun reset() = items.clear()
    override fun save(attempt: DeliveryAttempt): DeliveryAttempt {
        val saved = attempt.copy(id = attempt.id ?: (items.size + 1).toLong())
        items += saved
        return saved
    }
    override fun findByMessageId(messageId: MessageId): List<DeliveryAttempt> = items.filter { it.messageId == messageId }
    override fun deleteFinishedBefore(beforeMillis: Long): Long = 2
}

class FakeMxRecordRepository : MxRecordRepository, Component {
    override suspend fun saveAll(records: List<MxRecord>): List<MxRecord> = records
    override suspend fun findValidByDomain(domain: String, nowMillis: Long): List<MxRecord> = emptyList()
    override suspend fun deleteExpiredBefore(beforeMillis: Long): Long = 4
}

class FakeMailTransport : MailTransport, Component {
    var next = DeliveryTransportResult(DeliveryMode.DirectMx, true, smtpReply = SmtpReply(250, "250 OK"), port = 25)
    val calls = mutableListOf<DeliverEmailCommand>()
    fun reset() {
        next = DeliveryTransportResult(DeliveryMode.DirectMx, true, smtpReply = SmtpReply(250, "250 OK"), port = 25)
        calls.clear()
    }
    override suspend fun deliver(command: DeliverEmailCommand): DeliveryTransportResult {
        assertNotNull(command.message)
        calls += command
        return next
    }
}
