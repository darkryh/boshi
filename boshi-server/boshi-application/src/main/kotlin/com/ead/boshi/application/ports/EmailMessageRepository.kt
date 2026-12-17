package com.ead.boshi.application.ports

import com.ead.boshi.domain.EmailMessage
import com.ead.boshi.domain.MessageId

interface EmailMessageRepository {
    fun save(message: EmailMessage): EmailMessage
    fun findByMessageId(messageId: MessageId): EmailMessage?
    fun findByProjectAndMessageId(projectId: String, messageId: MessageId): EmailMessage?
    fun findByProjectAndIdempotencyKey(projectId: String, idempotencyKey: String): EmailMessage?
    fun findAll(page: Int, limit: Int): List<EmailMessage>
    fun findAllByProject(projectId: String, page: Int, limit: Int): List<EmailMessage>
    fun countMessages(): Long
    fun countMessagesByProject(projectId: String): Long
    fun deleteExpiredBefore(beforeMillis: Long): Long
}
