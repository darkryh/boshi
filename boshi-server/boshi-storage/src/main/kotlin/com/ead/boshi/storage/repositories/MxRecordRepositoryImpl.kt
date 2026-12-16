package com.ead.boshi.storage.repositories

import com.ead.boshi.application.ports.MxRecordRepository
import com.ead.boshi.domain.MxRecord
import com.ead.boshi.storage.mappers.toDomain
import com.ead.boshi.storage.mappers.toRecord
import com.ead.boshi.storage.records.MxRecordRecord
import com.ead.boshi.storage.tables.MxRecordsTable
import io.github.darkryh.katalyst.core.component.Service
import io.github.darkryh.katalyst.repositories.CrudRepository
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greater
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.lessEq
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.selectAll

/**
 * Record-level CRUD access. Kept separate from the domain port adapter because
 * CrudRepository.saveAll(List<MxRecordRecord>) and the port's saveAll(List<MxRecord>)
 * erase to the same JVM signature.
 */
class MxRecordRecordRepository : CrudRepository<Long, MxRecordRecord> {
    override val table: LongIdTable = MxRecordsTable
}

/**
 * Service (not plain Component) because the MX resolver calls this outside any
 * caller transaction during delivery: each method opens its own transaction and
 * joins an active one when nested (e.g. under CleanupUseCase).
 */
class MxRecordRepositoryImpl(
    private val recordRepository: MxRecordRecordRepository
) : MxRecordRepository, Service {

    override suspend fun saveAll(records: List<MxRecord>): List<MxRecord> {
        if (records.isEmpty()) return emptyList()
        return transaction {
            val domains = records.map { it.domain.lowercase() }.distinct()
            MxRecordsTable.deleteWhere { MxRecordsTable.domain inList domains }
            val normalized = records.map { it.copy(domain = it.domain.lowercase()).toRecord() }
            recordRepository.saveAll(normalized).map { it.toDomain() }
        }
    }

    override suspend fun findValidByDomain(domain: String, nowMillis: Long): List<MxRecord> =
        transaction {
            MxRecordsTable.selectAll()
                .where {
                    (MxRecordsTable.domain eq domain.lowercase()) and
                        (MxRecordsTable.expiresAtMillis greater nowMillis)
                }
                .map(recordRepository::map)
                .map { it.toDomain() }
                .sortedBy { it.priority }
        }

    override suspend fun deleteExpiredBefore(beforeMillis: Long): Long =
        transaction {
            MxRecordsTable.deleteWhere { MxRecordsTable.expiresAtMillis lessEq beforeMillis }.toLong()
        }
}
