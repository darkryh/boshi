package com.ead.boshi.storage

import com.ead.boshi.application.ports.DeliveryAttemptRepository
import com.ead.boshi.application.ports.DomainDeliveryStateRepository
import com.ead.boshi.application.ports.EmailMessageRepository
import com.ead.boshi.application.ports.EmailRecipientRepository
import com.ead.boshi.application.ports.MxRecordRepository
import com.ead.boshi.application.ports.SuppressionRepository
import com.ead.boshi.domain.DeliveryAttempt
import com.ead.boshi.domain.DeliveryFailureKind
import com.ead.boshi.domain.DeliveryMode
import com.ead.boshi.domain.DeliveryStatus
import com.ead.boshi.domain.DomainDeliveryState
import com.ead.boshi.domain.DomainDeliveryStatus
import com.ead.boshi.domain.EmailAddress
import com.ead.boshi.domain.EmailContent
import com.ead.boshi.domain.EmailMessage
import com.ead.boshi.domain.EmailRecipient
import com.ead.boshi.domain.MessageId
import com.ead.boshi.domain.MxRecord
import com.ead.boshi.domain.SuppressionEntry
import com.ead.boshi.domain.SuppressionReason
import com.ead.boshi.storage.tables.DatabaseSchemas
import com.ead.boshi.storage.tables.DeliveryAttemptsTable
import com.ead.boshi.storage.tables.DomainDeliveryStatesTable
import com.ead.boshi.storage.tables.EmailMessagesTable
import com.ead.boshi.storage.tables.EmailRecipientsTable
import com.ead.boshi.storage.tables.MxRecordsTable
import com.ead.boshi.storage.tables.SuppressionEntriesTable
import io.github.darkryh.katalyst.config.DatabaseConfig
import io.github.darkryh.katalyst.testing.core.KatalystTestEnvironment
import io.github.darkryh.katalyst.testing.core.katalystTestEnvironment
import io.github.darkryh.katalyst.transactions.manager.DatabaseTransactionManager
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class StorageRepositoryTest {
    private lateinit var env: KatalystTestEnvironment
    private lateinit var tx: DatabaseTransactionManager
    private lateinit var messages: EmailMessageRepository
    private lateinit var recipients: EmailRecipientRepository
    private lateinit var attempts: DeliveryAttemptRepository
    private lateinit var mxRecords: MxRecordRepository
    private lateinit var suppressions: SuppressionRepository
    private lateinit var domainStates: DomainDeliveryStateRepository

    @BeforeEach
    fun setUp() {
        env = katalystTestEnvironment {
            database(testDbConfig())
            scan("com.ead.boshi.storage")
        }
        tx = env.get()
        messages = env.get()
        recipients = env.get()
        attempts = env.get()
        mxRecords = env.get()
        suppressions = env.get()
        domainStates = env.get()
    }

    @AfterEach
    fun tearDown() {
        env.close()
    }

    @Test
    fun `mail storage tables are owned by the service mail schema`() {
        val tables = listOf(
            EmailMessagesTable,
            EmailRecipientsTable,
            DeliveryAttemptsTable,
            MxRecordsTable,
            DomainDeliveryStatesTable,
            SuppressionEntriesTable
        )

        assertEquals(tables.size, tables.count { it.schemaName == DatabaseSchemas.Mail })
        assertEquals(
            listOf(
                "service_mail.email_messages",
                "service_mail.email_recipients",
                "service_mail.delivery_attempts",
                "service_mail.mx_records",
                "service_mail.domain_delivery_states",
                "service_mail.suppression_entries"
            ),
            tables.map { it.tableName }
        )
    }

    @Test
    fun `message recipient and attempt round trip`() = runBlocking {
        tx.transaction {
            val savedMessage = messages.save(sampleMessage())
            assertNotNull(savedMessage.id)
            assertEquals("sender@example.com", messages.findByMessageId(MessageId("msg-1"))?.sender?.value)

            val savedRecipient = recipients.save(sampleRecipient())
            assertNotNull(savedRecipient.id)
            assertEquals(1, recipients.findByMessageId(MessageId("msg-1")).size)

            val savedAttempt = attempts.save(sampleAttempt(savedRecipient.id!!))
            assertNotNull(savedAttempt.id)
            assertEquals(DeliveryFailureKind.TemporarySmtpFailure, attempts.findByMessageId(MessageId("msg-1")).single().failureKind)
        }
    }

    @Test
    fun `due queries and status counts are accurate`() = runBlocking {
        tx.transaction {
            messages.save(sampleMessage())
            recipients.save(sampleRecipient(id = null, email = "due@example.com", status = DeliveryStatus.Queued, nextAttempt = 1_000L))
            recipients.save(sampleRecipient(id = null, email = "future@example.com", status = DeliveryStatus.Queued, nextAttempt = 9_000L))
            recipients.save(sampleRecipient(id = null, email = "retry@example.com", status = DeliveryStatus.TemporarilyFailed, nextAttempt = 1_000L))

            assertEquals(1, recipients.findQueuedDue(2_000L, 10).size)
            assertEquals("due@example.com", recipients.findQueuedDue(2_000L, 10).single().recipient.value)
            assertEquals(1, recipients.findRetryDue(2_000L, 10).size)
            assertEquals(2, recipients.countByStatus(DeliveryStatus.Queued))
        }
    }

    @Test
    fun `claim queued due leases recipients once`() = runBlocking {
        tx.transaction {
            messages.save(sampleMessage())
            recipients.save(sampleRecipient(id = null, email = "due@example.com", status = DeliveryStatus.Queued, nextAttempt = 1_000L))

            val claimed = recipients.claimQueuedDue(2_000L, 10, "worker-1", 30_000L)
            val duplicate = recipients.claimQueuedDue(2_000L, 10, "worker-2", 30_000L)

            assertEquals(1, claimed.size)
            assertEquals(0, duplicate.size)
            assertEquals(DeliveryStatus.Delivering, claimed.single().status)
            assertEquals("worker-1", claimed.single().leaseOwner)
            assertEquals(32_000L, claimed.single().leaseExpiresAtMillis)
        }
    }

    @Test
    fun `release expired leases requeues delivering recipients`() = runBlocking {
        tx.transaction {
            messages.save(sampleMessage())
            recipients.save(
                sampleRecipient(id = null, status = DeliveryStatus.Delivering, nextAttempt = null).copy(
                    leaseOwner = "worker-1",
                    leaseExpiresAtMillis = 1_000L
                )
            )

            assertEquals(1, recipients.releaseExpiredLeases(2_000L))
            val recipient = recipients.findByMessageId(MessageId("msg-1")).single()
            assertEquals(DeliveryStatus.Queued, recipient.status)
            assertEquals(2_000L, recipient.nextAttemptAtMillis)
            assertEquals(null, recipient.leaseOwner)
        }
    }

    @Test
    fun `mx cache returns valid sorted records and refresh is idempotent`() = runBlocking {
        tx.transaction {
            mxRecords.saveAll(listOf(
                MxRecord(domain = "example.com", host = "mx2.example.com", priority = 20, resolvedAtMillis = 1L, expiresAtMillis = 10_000L),
                MxRecord(domain = "example.com", host = "mx1.example.com", priority = 10, resolvedAtMillis = 1L, expiresAtMillis = 10_000L)
            ))
            assertEquals(listOf("mx1.example.com", "mx2.example.com"), mxRecords.findValidByDomain("example.com", 2_000L).map { it.host })

            mxRecords.saveAll(listOf(
                MxRecord(domain = "example.com", host = "mx3.example.com", priority = 5, resolvedAtMillis = 2L, expiresAtMillis = 20_000L)
            ))
            assertEquals(listOf("mx3.example.com"), mxRecords.findValidByDomain("example.com", 3_000L).map { it.host })
        }
    }

    @Test
    fun `suppression and domain delivery state round trip`() = runBlocking {
        tx.transaction {
            suppressions.save(
                SuppressionEntry(
                    email = EmailAddress.parse("blocked@example.com"),
                    reason = SuppressionReason.Bounce,
                    source = "test",
                    createdAtMillis = 1_000L,
                    expiresAtMillis = 10_000L
                )
            )
            assertEquals(
                SuppressionReason.Bounce,
                suppressions.findActiveByEmail(EmailAddress.parse("blocked@example.com"), 2_000L)?.reason
            )
            assertEquals(null, suppressions.findActiveByEmail(EmailAddress.parse("blocked@example.com"), 20_000L))

            domainStates.save(
                DomainDeliveryState(
                    domain = "Example.com",
                    status = DomainDeliveryStatus.Paused,
                    consecutiveTemporaryFailures = 3,
                    pausedUntilMillis = 60_000L,
                    updatedAtMillis = 2_000L
                )
            )
            val updated = domainStates.save(
                DomainDeliveryState(
                    domain = "example.com",
                    status = DomainDeliveryStatus.Active,
                    consecutiveTemporaryFailures = 0,
                    lastSuccessAtMillis = 70_000L,
                    updatedAtMillis = 70_000L
                )
            )

            assertEquals(updated.id, domainStates.findByDomain("EXAMPLE.COM")?.id)
            assertEquals(DomainDeliveryStatus.Active, domainStates.findByDomain("example.com")?.status)
            assertEquals(1, domainStates.findByDomain("example.com")?.id)
        }
    }

    @Test
    fun `cleanup methods delete expected data`() = runBlocking {
        tx.transaction {
            messages.save(sampleMessage(expiresAt = 1_000L))
            val recipient = recipients.save(sampleRecipient(status = DeliveryStatus.PermanentlyFailed, nextAttempt = null))
            recipients.save(sampleRecipient(email = "delivered@example.com", status = DeliveryStatus.Delivered, nextAttempt = null))
            recipients.save(sampleRecipient(email = "cancelled@example.com", status = DeliveryStatus.Cancelled, nextAttempt = null))
            recipients.save(sampleRecipient(email = "queued@example.com", status = DeliveryStatus.Queued, nextAttempt = 3_000L))
            attempts.save(sampleAttempt(recipient.id!!, finishedAt = 1_000L))
            mxRecords.saveAll(listOf(MxRecord(domain = "expired.com", host = "mx.expired.com", priority = 10, resolvedAtMillis = 1L, expiresAtMillis = 1_000L)))

            assertEquals(1, messages.deleteExpiredBefore(2_000L))
            assertEquals(1, attempts.deleteFinishedBefore(2_000L))
            assertEquals(3, recipients.deleteTerminalBefore(2_000L))
            assertEquals(1, recipients.countByStatus(DeliveryStatus.Queued))
            assertEquals(1, mxRecords.deleteExpiredBefore(2_000L))
        }
    }

    private fun sampleMessage(expiresAt: Long = 100_000L) = EmailMessage(
        messageId = MessageId("msg-1"),
        sender = EmailAddress.parse("sender@example.com"),
        content = EmailContent("Subject", "<p>Hello</p>"),
        contentHash = "hash",
        submittedAtMillis = 1_000L,
        expiresAtMillis = expiresAt,
        sourceIp = "127.0.0.1"
    )

    private fun sampleRecipient(
        id: Long? = null,
        email: String = "recipient@example.com",
        status: DeliveryStatus = DeliveryStatus.Queued,
        nextAttempt: Long? = 1_000L
    ) = EmailRecipient(
        id = id,
        messageId = MessageId("msg-1"),
        recipient = EmailAddress.parse(email),
        status = status,
        nextAttemptAtMillis = nextAttempt,
        attemptCount = 0,
        createdAtMillis = 1_000L,
        updatedAtMillis = 1_000L
    )

    private fun sampleAttempt(recipientId: Long, finishedAt: Long = 2_000L) = DeliveryAttempt(
        messageId = MessageId("msg-1"),
        recipientId = recipientId,
        attemptNumber = 1,
        transportMode = DeliveryMode.DirectMx,
        mxHost = "mx.example.com",
        mxPriority = 10,
        port = 25,
        startedAtMillis = 1_000L,
        finishedAtMillis = finishedAt,
        smtpReplyCode = 421,
        smtpReplyText = "421 later",
        failureKind = DeliveryFailureKind.TemporarySmtpFailure,
        resultStatus = DeliveryStatus.TemporarilyFailed
    )

    private fun testDbConfig() = DatabaseConfig(
        url = "jdbc:h2:mem:storage_${System.nanoTime()};DB_CLOSE_DELAY=-1;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE",
        driver = "org.h2.Driver",
        username = "sa",
        password = ""
    )
}
