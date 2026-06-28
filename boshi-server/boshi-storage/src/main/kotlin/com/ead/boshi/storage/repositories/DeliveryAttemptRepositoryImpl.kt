package com.ead.boshi.storage.repositories

import com.ead.boshi.application.ports.DeliveryAttemptRepository
import com.ead.boshi.domain.DeliveryAttempt
import com.ead.boshi.domain.MessageId
import com.ead.boshi.storage.mappers.toDomain
import com.ead.boshi.storage.mappers.toRecord
import com.ead.boshi.storage.records.DeliveryAttemptRecord
import com.ead.boshi.storage.tables.DeliveryAttemptsTable
import io.github.darkryh.katalyst.repositories.CrudRepository
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.lessEq
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.selectAll

class DeliveryAttemptRepositoryImpl : DeliveryAttemptRepository, CrudRepository<Long, DeliveryAttemptRecord> {
    override val table: LongIdTable = DeliveryAttemptsTable

    override fun save(attempt: DeliveryAttempt): DeliveryAttempt = save(attempt.toRecord()).toDomain()

    override fun findByMessageId(messageId: MessageId): List<DeliveryAttempt> =
        DeliveryAttemptsTable.selectAll()
            .where { DeliveryAttemptsTable.messageId eq messageId.value }
            .map(::map)
            .map { it.toDomain() }

    override fun deleteFinishedBefore(beforeMillis: Long): Long =
        DeliveryAttemptsTable.deleteWhere { DeliveryAttemptsTable.finishedAtMillis lessEq beforeMillis }.toLong()
}
