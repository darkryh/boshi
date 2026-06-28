package com.ead.boshi.application.usecases

import com.ead.boshi.application.ports.Clock
import com.ead.boshi.application.ports.DeliverEmailCommand
import com.ead.boshi.application.ports.DeliveryAttemptRepository
import com.ead.boshi.application.ports.DeliveryTransportResult
import com.ead.boshi.application.ports.EmailMessageRepository
import com.ead.boshi.application.ports.EmailRecipientRepository
import com.ead.boshi.application.ports.IdGenerator
import com.ead.boshi.application.ports.MailTransport
import com.ead.boshi.application.ports.MxRecordRepository
import com.ead.boshi.domain.DeliveryAttempt
import com.ead.boshi.domain.DeliveryFailureKind
import com.ead.boshi.domain.DeliveryMode
import com.ead.boshi.domain.DeliveryStatus
import com.ead.boshi.domain.EmailMessage
import com.ead.boshi.domain.EmailRecipient
import com.ead.boshi.domain.MessageId
import com.ead.boshi.domain.MessageNotFoundException
import com.ead.boshi.domain.MxRecord
import com.ead.boshi.domain.SmtpReply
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
    private lateinit var attempts: FakeDeliveryAttemptRepository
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
                "boshi.retention.messageBodyDays" to 3,
                "boshi.retention.deliveryAttemptDays" to 7,
                "boshi.retention.permanentlyFailedDays" to 5
            ))
        }
        messages = env.get()
        recipients = env.get()
        attempts = env.get()
        transport = env.get()
        clock = env.get()
        messages.reset()
        recipients.reset()
        attempts.reset()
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
                subject = "Hello",
                html = "<p>Hello</p>",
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
        assertEquals(3, result.expiredPermanentFailures)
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
    override fun findAll(page: Int, limit: Int): List<EmailMessage> = items.drop((page - 1) * limit).take(limit)
    override fun countMessages(): Long = items.size.toLong()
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
    override fun findByMessageIds(messageIds: List<MessageId>): List<EmailRecipient> = items.filter { it.messageId in messageIds }
    override fun findQueuedDue(nowMillis: Long, limit: Int): List<EmailRecipient> =
        items.filter { it.status == DeliveryStatus.Queued && (it.nextAttemptAtMillis ?: Long.MAX_VALUE) <= nowMillis }.take(limit)
    override fun findRetryDue(nowMillis: Long, limit: Int): List<EmailRecipient> =
        items.filter { it.status == DeliveryStatus.TemporarilyFailed && (it.nextAttemptAtMillis ?: Long.MAX_VALUE) <= nowMillis }.take(limit)
    override fun countByStatus(status: DeliveryStatus): Long = items.count { it.status == status }.toLong()
    override fun deletePermanentlyFailedBefore(beforeMillis: Long): Long = 3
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
    override fun saveAll(records: List<MxRecord>): List<MxRecord> = records
    override fun findValidByDomain(domain: String, nowMillis: Long): List<MxRecord> = emptyList()
    override fun deleteExpiredBefore(beforeMillis: Long): Long = 4
}

class FakeMailTransport : MailTransport, Component {
    var next = DeliveryTransportResult(DeliveryMode.DirectMx, true, smtpReply = SmtpReply(250, "250 OK"), port = 25)
    fun reset() {
        next = DeliveryTransportResult(DeliveryMode.DirectMx, true, smtpReply = SmtpReply(250, "250 OK"), port = 25)
    }
    override fun deliver(command: DeliverEmailCommand): DeliveryTransportResult {
        assertNotNull(command.message)
        return next
    }
}
