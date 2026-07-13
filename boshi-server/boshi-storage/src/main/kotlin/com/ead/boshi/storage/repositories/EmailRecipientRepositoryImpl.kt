package com.ead.boshi.storage.repositories

import com.ead.boshi.application.ports.EmailRecipientRepository
import com.ead.boshi.domain.DeliveryStatus
import com.ead.boshi.domain.EmailRecipient
import com.ead.boshi.domain.MessageId
import com.ead.boshi.storage.mappers.toDomain
import com.ead.boshi.storage.mappers.toRecord
import com.ead.boshi.storage.records.EmailRecipientRecord
import com.ead.boshi.storage.tables.EmailRecipientsTable
import io.github.darkryh.katalyst.core.component.Component
import io.github.darkryh.katalyst.repositories.CrudRepository
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.lessEq
import org.jetbrains.exposed.v1.jdbc.update
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.selectAll

/**
 * Record-level CRUD access. Kept separate from the domain port adapter because
 * CrudRepository.saveAll(List<EmailRecipientRecord>) and the port's
 * saveAll(List<EmailRecipient>) erase to the same JVM signature.
 */
class EmailRecipientRecordRepository : CrudRepository<Long, EmailRecipientRecord> {
    override val table: LongIdTable = EmailRecipientsTable
}

class EmailRecipientRepositoryImpl(
    private val recordRepository: EmailRecipientRecordRepository
) : EmailRecipientRepository, Component {

    override fun save(recipient: EmailRecipient): EmailRecipient =
        recordRepository.save(recipient.toRecord()).toDomain()

    override fun saveAll(recipients: List<EmailRecipient>): List<EmailRecipient> =
        recipients.map { save(it) }

    override fun findByMessageId(messageId: MessageId): List<EmailRecipient> =
        EmailRecipientsTable.selectAll()
            .where { EmailRecipientsTable.messageId eq messageId.value }
            .map(recordRepository::map)
            .map { it.toDomain() }

    override fun findByProjectAndMessageId(projectId: String, messageId: MessageId): List<EmailRecipient> =
        EmailRecipientsTable.selectAll()
            .where {
                (EmailRecipientsTable.projectId eq projectId) and
                    (EmailRecipientsTable.messageId eq messageId.value)
            }
            .map(recordRepository::map)
            .map { it.toDomain() }

    override fun findByMessageIds(messageIds: List<MessageId>): List<EmailRecipient> {
        if (messageIds.isEmpty()) return emptyList()
        return EmailRecipientsTable.selectAll()
            .where { EmailRecipientsTable.messageId inList messageIds.map { it.value } }
            .map(recordRepository::map)
            .map { it.toDomain() }
    }

    override fun findByProjectAndMessageIds(projectId: String, messageIds: List<MessageId>): List<EmailRecipient> {
        if (messageIds.isEmpty()) return emptyList()
        return EmailRecipientsTable.selectAll()
            .where {
                (EmailRecipientsTable.projectId eq projectId) and
                    (EmailRecipientsTable.messageId inList messageIds.map { it.value })
            }
            .map(recordRepository::map)
            .map { it.toDomain() }
    }

    override fun findQueuedDue(nowMillis: Long, limit: Int): List<EmailRecipient> =
        findDue(DeliveryStatus.Queued, nowMillis, limit)

    override fun findRetryDue(nowMillis: Long, limit: Int): List<EmailRecipient> =
        findDue(DeliveryStatus.TemporarilyFailed, nowMillis, limit)

    override fun claimQueuedDue(nowMillis: Long, limit: Int, owner: String, leaseMillis: Long): List<EmailRecipient> =
        claimDue(DeliveryStatus.Queued, nowMillis, limit, owner, leaseMillis)

    override fun claimRetryDue(nowMillis: Long, limit: Int, owner: String, leaseMillis: Long): List<EmailRecipient> =
        claimDue(DeliveryStatus.TemporarilyFailed, nowMillis, limit, owner, leaseMillis)

    override fun releaseExpiredLeases(nowMillis: Long): Int {
        return EmailRecipientsTable.update({
            (EmailRecipientsTable.status eq DeliveryStatus.Delivering.name) and
                (EmailRecipientsTable.leaseExpiresAtMillis lessEq nowMillis)
        }) {
            it[status] = DeliveryStatus.Queued.name
            it[nextAttemptAtMillis] = nowMillis
            it[leaseOwner] = null
            it[leaseExpiresAtMillis] = null
            it[updatedAtMillis] = nowMillis
        }
    }

    override fun countByStatus(status: DeliveryStatus): Long =
        EmailRecipientsTable.selectAll()
            .where { EmailRecipientsTable.status eq status.name }
            .count()

    override fun countByProjectAndStatus(projectId: String, status: DeliveryStatus): Long =
        EmailRecipientsTable.selectAll()
            .where {
                (EmailRecipientsTable.projectId eq projectId) and
                    (EmailRecipientsTable.status eq status.name)
            }
            .count()

    override fun deleteTerminalBefore(beforeMillis: Long): Long =
        EmailRecipientsTable.deleteWhere {
            (EmailRecipientsTable.status inList DeliveryStatus.entries.filter { it.isTerminal }.map { it.name }) and
                (EmailRecipientsTable.updatedAtMillis lessEq beforeMillis)
        }.toLong()

    private fun findDue(status: DeliveryStatus, nowMillis: Long, limit: Int): List<EmailRecipient> =
        EmailRecipientsTable.selectAll()
            .where {
                (EmailRecipientsTable.status eq status.name) and
                    (EmailRecipientsTable.nextAttemptAtMillis lessEq nowMillis)
            }
            .limit(limit)
            .map(recordRepository::map)
            .map { it.toDomain() }

    private fun findDueIds(status: DeliveryStatus, nowMillis: Long, limit: Int): List<Long> =
        EmailRecipientsTable.selectAll()
            .where {
                (EmailRecipientsTable.status eq status.name) and
                    (EmailRecipientsTable.nextAttemptAtMillis lessEq nowMillis)
            }
            .limit(limit)
            .map { it[EmailRecipientsTable.id].value }

    private fun claimDue(
        status: DeliveryStatus,
        nowMillis: Long,
        limit: Int,
        owner: String,
        leaseMillis: Long
    ): List<EmailRecipient> {
        val claimed = mutableListOf<EmailRecipient>()
        findDueIds(status, nowMillis, limit).forEach { id ->
            val updated = EmailRecipientsTable.update({
                (EmailRecipientsTable.id eq id) and
                    (EmailRecipientsTable.status eq status.name) and
                    (EmailRecipientsTable.nextAttemptAtMillis lessEq nowMillis)
            }) {
                it[EmailRecipientsTable.status] = DeliveryStatus.Delivering.name
                it[leaseOwner] = owner
                it[leaseExpiresAtMillis] = nowMillis + leaseMillis
                it[updatedAtMillis] = nowMillis
            }
            if (updated == 1) {
                findById(id)?.let(claimed::add)
            }
        }
        return claimed
    }

    private fun findById(id: Long): EmailRecipient? =
        EmailRecipientsTable.selectAll()
            .where { EmailRecipientsTable.id eq id }
            .limit(1)
            .firstOrNull()
            ?.let(recordRepository::map)
            ?.toDomain()
}
