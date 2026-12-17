package com.ead.boshi.storage.repositories

import com.ead.boshi.application.ports.EmailMessageRepository
import com.ead.boshi.domain.EmailMessage
import com.ead.boshi.domain.MessageId
import com.ead.boshi.storage.mappers.toDomain
import com.ead.boshi.storage.mappers.toRecord
import com.ead.boshi.storage.records.EmailMessageRecord
import com.ead.boshi.storage.tables.EmailMessagesTable
import io.github.darkryh.katalyst.repositories.CrudRepository
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.lessEq
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.selectAll

class EmailMessageRepositoryImpl : EmailMessageRepository, CrudRepository<Long, EmailMessageRecord> {
    override val table: LongIdTable = EmailMessagesTable

    override fun save(message: EmailMessage): EmailMessage = save(message.toRecord()).toDomain()

    override fun findByMessageId(messageId: MessageId): EmailMessage? =
        EmailMessagesTable.selectAll()
            .where { EmailMessagesTable.messageId eq messageId.value }
            .limit(1)
            .firstOrNull()
            ?.let(::map)
            ?.toDomain()

    override fun findByProjectAndMessageId(projectId: String, messageId: MessageId): EmailMessage? =
        EmailMessagesTable.selectAll()
            .where {
                (EmailMessagesTable.projectId eq projectId) and
                    (EmailMessagesTable.messageId eq messageId.value)
            }
            .limit(1)
            .firstOrNull()
            ?.let(::map)
            ?.toDomain()

    override fun findByProjectAndIdempotencyKey(projectId: String, idempotencyKey: String): EmailMessage? =
        EmailMessagesTable.selectAll()
            .where {
                (EmailMessagesTable.projectId eq projectId) and
                    (EmailMessagesTable.idempotencyKey eq idempotencyKey)
            }
            .limit(1)
            .firstOrNull()
            ?.let(::map)
            ?.toDomain()

    override fun findAll(page: Int, limit: Int): List<EmailMessage> =
        EmailMessagesTable.selectAll()
            .limit(limit)
            .offset(((page - 1) * limit).toLong())
            .map(::map)
            .map { it.toDomain() }

    override fun findAllByProject(projectId: String, page: Int, limit: Int): List<EmailMessage> =
        EmailMessagesTable.selectAll()
            .where { EmailMessagesTable.projectId eq projectId }
            .limit(limit)
            .offset(((page - 1) * limit).toLong())
            .map(::map)
            .map { it.toDomain() }

    override fun countMessages(): Long = EmailMessagesTable.selectAll().count()

    override fun countMessagesByProject(projectId: String): Long =
        EmailMessagesTable.selectAll()
            .where { EmailMessagesTable.projectId eq projectId }
            .count()

    override fun deleteExpiredBefore(beforeMillis: Long): Long =
        EmailMessagesTable.deleteWhere { EmailMessagesTable.expiresAtMillis lessEq beforeMillis }.toLong()
}
