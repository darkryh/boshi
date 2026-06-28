package com.ead.boshi.storage.repositories

import com.ead.boshi.application.ports.EmailRecipientRepository
import com.ead.boshi.domain.DeliveryStatus
import com.ead.boshi.domain.EmailRecipient
import com.ead.boshi.domain.MessageId
import com.ead.boshi.storage.mappers.toDomain
import com.ead.boshi.storage.mappers.toRecord
import com.ead.boshi.storage.records.EmailRecipientRecord
import com.ead.boshi.storage.tables.EmailRecipientsTable
import io.github.darkryh.katalyst.repositories.CrudRepository
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.lessEq
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.selectAll

class EmailRecipientRepositoryImpl : EmailRecipientRepository, CrudRepository<Long, EmailRecipientRecord> {
    override val table: LongIdTable = EmailRecipientsTable

    override fun save(recipient: EmailRecipient): EmailRecipient = save(recipient.toRecord()).toDomain()

    override fun saveAll(recipients: List<EmailRecipient>): List<EmailRecipient> =
        recipients.map { save(it) }

    override fun findByMessageId(messageId: MessageId): List<EmailRecipient> =
        EmailRecipientsTable.selectAll()
            .where { EmailRecipientsTable.messageId eq messageId.value }
            .map(::map)
            .map { it.toDomain() }

    override fun findByMessageIds(messageIds: List<MessageId>): List<EmailRecipient> {
        if (messageIds.isEmpty()) return emptyList()
        return EmailRecipientsTable.selectAll()
            .where { EmailRecipientsTable.messageId inList messageIds.map { it.value } }
            .map(::map)
            .map { it.toDomain() }
    }

    override fun findQueuedDue(nowMillis: Long, limit: Int): List<EmailRecipient> =
        findDue(DeliveryStatus.Queued, nowMillis, limit)

    override fun findRetryDue(nowMillis: Long, limit: Int): List<EmailRecipient> =
        findDue(DeliveryStatus.TemporarilyFailed, nowMillis, limit)

    override fun countByStatus(status: DeliveryStatus): Long =
        EmailRecipientsTable.selectAll()
            .where { EmailRecipientsTable.status eq status.name }
            .count()

    override fun deletePermanentlyFailedBefore(beforeMillis: Long): Long =
        EmailRecipientsTable.deleteWhere {
            (EmailRecipientsTable.status eq DeliveryStatus.PermanentlyFailed.name) and
                (EmailRecipientsTable.updatedAtMillis lessEq beforeMillis)
        }.toLong()

    private fun findDue(status: DeliveryStatus, nowMillis: Long, limit: Int): List<EmailRecipient> =
        EmailRecipientsTable.selectAll()
            .where {
                (EmailRecipientsTable.status eq status.name) and
                    (EmailRecipientsTable.nextAttemptAtMillis lessEq nowMillis)
            }
            .limit(limit)
            .map(::map)
            .map { it.toDomain() }
}
