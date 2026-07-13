package com.ead.boshi.application.ports

import com.ead.boshi.domain.DeliveryStatus
import com.ead.boshi.domain.EmailRecipient
import com.ead.boshi.domain.MessageId

interface EmailRecipientRepository {
    fun save(recipient: EmailRecipient): EmailRecipient
    fun saveAll(recipients: List<EmailRecipient>): List<EmailRecipient>
    fun findByMessageId(messageId: MessageId): List<EmailRecipient>
    fun findByProjectAndMessageId(projectId: String, messageId: MessageId): List<EmailRecipient>
    fun findByMessageIds(messageIds: List<MessageId>): List<EmailRecipient>
    fun findByProjectAndMessageIds(projectId: String, messageIds: List<MessageId>): List<EmailRecipient>
    fun findQueuedDue(nowMillis: Long, limit: Int): List<EmailRecipient>
    fun findRetryDue(nowMillis: Long, limit: Int): List<EmailRecipient>
    fun claimQueuedDue(nowMillis: Long, limit: Int, owner: String, leaseMillis: Long): List<EmailRecipient>
    fun claimRetryDue(nowMillis: Long, limit: Int, owner: String, leaseMillis: Long): List<EmailRecipient>
    fun releaseExpiredLeases(nowMillis: Long): Int
    fun countByStatus(status: DeliveryStatus): Long
    fun countByProjectAndStatus(projectId: String, status: DeliveryStatus): Long
    /**
     * Removes recipients whose delivery can no longer progress. Keeping these
     * records forever would make the delivery registry grow without bound.
     */
    fun deleteTerminalBefore(beforeMillis: Long): Long
}
