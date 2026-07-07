package com.ead.boshi.storage.repositories

import com.ead.boshi.application.ports.SuppressionRepository
import com.ead.boshi.domain.EmailAddress
import com.ead.boshi.domain.SuppressionEntry
import com.ead.boshi.storage.mappers.toDomain
import com.ead.boshi.storage.mappers.toRecord
import com.ead.boshi.storage.records.SuppressionEntryRecord
import com.ead.boshi.storage.tables.SuppressionEntriesTable
import io.github.darkryh.katalyst.core.component.Component
import io.github.darkryh.katalyst.repositories.CrudRepository
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.selectAll

class SuppressionEntryRecordRepository : CrudRepository<Long, SuppressionEntryRecord> {
    override val table: LongIdTable = SuppressionEntriesTable
}

class SuppressionRepositoryImpl(
    private val recordRepository: SuppressionEntryRecordRepository
) : SuppressionRepository, Component {
    override fun save(entry: SuppressionEntry): SuppressionEntry =
        recordRepository.save(entry.copy(email = EmailAddress.parse(entry.email.value)).toRecord()).toDomain()

    override fun findActiveByEmail(email: EmailAddress, nowMillis: Long): SuppressionEntry? =
        SuppressionEntriesTable.selectAll()
            .where { SuppressionEntriesTable.email eq email.value }
            .map(recordRepository::map)
            .map { it.toDomain() }
            .filter { it.isActive(nowMillis) }
            .maxByOrNull { it.createdAtMillis }

    override fun findActiveByProjectAndEmail(projectId: String, email: EmailAddress, nowMillis: Long): SuppressionEntry? =
        SuppressionEntriesTable.selectAll()
            .where {
                (SuppressionEntriesTable.projectId eq projectId) and
                    (SuppressionEntriesTable.email eq email.value)
            }
            .map(recordRepository::map)
            .map { it.toDomain() }
            .filter { it.isActive(nowMillis) }
            .maxByOrNull { it.createdAtMillis }
}
