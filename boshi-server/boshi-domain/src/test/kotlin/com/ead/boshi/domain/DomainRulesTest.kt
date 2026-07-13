package com.ead.boshi.domain

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class DomainRulesTest {
    @Test
    fun `valid email address is normalized`() {
        val email = EmailAddress.parse(" Sender@Example.COM ")
        assertEquals("sender@example.com", email.value)
        assertEquals("example.com", email.domain)
    }

    @Test
    fun `invalid email address is rejected`() {
        listOf("", "not-an-email", "@example.com", "local@", "a@").forEach {
            assertThrows<InvalidEmailAddressException> { EmailAddress.parse(it) }
        }
    }

    @Test
    fun `email content rejects invalid subject and body`() {
        assertThrows<IllegalArgumentException> { EmailContent("", "<p>Hello</p>") }
        assertThrows<IllegalArgumentException> { EmailContent("Subject", "") }
        assertThrows<IllegalArgumentException> { EmailContent("x".repeat(501), "<p>Hello</p>") }
    }

    @Test
    fun `message id rejects blank and oversized values`() {
        assertThrows<IllegalArgumentException> { MessageId("") }
        assertThrows<IllegalArgumentException> { MessageId("x".repeat(256)) }
    }

    @Test
    fun `only terminal delivery statuses are terminal`() {
        assertTrue(DeliveryStatus.Delivered.isTerminal)
        assertTrue(DeliveryStatus.PermanentlyFailed.isTerminal)
        assertTrue(DeliveryStatus.Cancelled.isTerminal)
        assertFalse(DeliveryStatus.Queued.isTerminal)
        assertFalse(DeliveryStatus.Delivering.isTerminal)
        assertFalse(DeliveryStatus.TemporarilyFailed.isTerminal)
    }

    @Test
    fun `smtp reply classification follows reply code family`() {
        assertTrue(SmtpReply.parse("250 OK").isSuccess)
        assertTrue(SmtpReply.parse("421 Try later").isTemporaryFailure)
        assertTrue(SmtpReply.parse("550 No such user").isPermanentFailure)
        assertEquals(250, SmtpReply.parse("250-mx.example.com\n250 STARTTLS").code)
    }

    @Test
    fun `retry policy retries temporary failures but not permanent failures`() {
        val policy = RetryPolicy(maxAttempts = 3, initialDelaySeconds = 10, maxDelaySeconds = 100, backoffMultiplier = 2.0)

        assertTrue(policy.shouldRetry(1, DeliveryFailureKind.TemporarySmtpFailure))
        assertFalse(policy.shouldRetry(1, DeliveryFailureKind.PermanentSmtpFailure))
        assertFalse(policy.shouldRetry(3, DeliveryFailureKind.Timeout))
        assertEquals(20_000L, policy.delayMillis(2))
    }

    @Test
    fun `policies reject invalid configuration`() {
        assertThrows<IllegalArgumentException> { RetryPolicy(maxAttempts = 0) }
        assertThrows<IllegalArgumentException> { RetryPolicy(initialDelaySeconds = 0) }
        assertThrows<IllegalArgumentException> { RetryPolicy(maxDelaySeconds = 1, initialDelaySeconds = 2) }
        assertThrows<IllegalArgumentException> { RetentionPolicy(messageBodyDays = 0) }
        assertThrows<IllegalArgumentException> { RetentionPolicy(deliveryAttemptDays = 0) }
        assertThrows<IllegalArgumentException> { RetentionPolicy(terminalRecipientDays = 0) }
    }
}
