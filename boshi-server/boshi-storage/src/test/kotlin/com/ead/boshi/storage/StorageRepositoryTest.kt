package com.ead.boshi.storage

import com.ead.boshi.application.ports.DeliveryAttemptRepository
import com.ead.boshi.application.ports.EmailMessageRepository
import com.ead.boshi.application.ports.EmailRecipientRepository
import com.ead.boshi.application.ports.MxRecordRepository
import com.ead.boshi.domain.DeliveryAttempt
import com.ead.boshi.domain.DeliveryFailureKind
import com.ead.boshi.domain.DeliveryMode
import com.ead.boshi.domain.DeliveryStatus
import com.ead.boshi.domain.EmailAddress
import com.ead.boshi.domain.EmailContent
import com.ead.boshi.domain.EmailMessage
import com.ead.boshi.domain.EmailRecipient
import com.ead.boshi.domain.MessageId
import com.ead.boshi.domain.MxRecord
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
    }

    @AfterEach
    fun tearDown() {
        env.close()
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
    fun `cleanup methods delete expected data`() = runBlocking {
        tx.transaction {
            messages.save(sampleMessage(expiresAt = 1_000L))
            val recipient = recipients.save(sampleRecipient(status = DeliveryStatus.PermanentlyFailed, nextAttempt = null))
            attempts.save(sampleAttempt(recipient.id!!, finishedAt = 1_000L))
            mxRecords.saveAll(listOf(MxRecord(domain = "expired.com", host = "mx.expired.com", priority = 10, resolvedAtMillis = 1L, expiresAtMillis = 1_000L)))

            assertEquals(1, messages.deleteExpiredBefore(2_000L))
            assertEquals(1, attempts.deleteFinishedBefore(2_000L))
            assertEquals(1, recipients.deletePermanentlyFailedBefore(2_000L))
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
