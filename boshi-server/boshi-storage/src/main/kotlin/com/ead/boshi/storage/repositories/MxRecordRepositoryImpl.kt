package com.ead.boshi.storage.repositories

import com.ead.boshi.application.ports.MxRecordRepository
import com.ead.boshi.domain.MxRecord
import com.ead.boshi.storage.mappers.toDomain
import com.ead.boshi.storage.mappers.toRecord
import com.ead.boshi.storage.records.MxRecordRecord
import com.ead.boshi.storage.tables.MxRecordsTable
import io.github.darkryh.katalyst.repositories.CrudRepository
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greater
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.lessEq
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.selectAll

class MxRecordRepositoryImpl : MxRecordRepository, CrudRepository<Long, MxRecordRecord> {
    override val table: LongIdTable = MxRecordsTable

    override fun saveAll(records: List<MxRecord>): List<MxRecord> {
        if (records.isEmpty()) return emptyList()
        val domains = records.map { it.domain.lowercase() }.distinct()
        MxRecordsTable.deleteWhere { MxRecordsTable.domain inList domains }
        return records.map { save(it.copy(domain = it.domain.lowercase()).toRecord()).toDomain() }
    }

    override fun findValidByDomain(domain: String, nowMillis: Long): List<MxRecord> =
        MxRecordsTable.selectAll()
            .where {
                (MxRecordsTable.domain eq domain.lowercase()) and
                    (MxRecordsTable.expiresAtMillis greater nowMillis)
            }
            .map(::map)
            .map { it.toDomain() }
            .sortedBy { it.priority }

    override fun deleteExpiredBefore(beforeMillis: Long): Long =
        MxRecordsTable.deleteWhere { MxRecordsTable.expiresAtMillis lessEq beforeMillis }.toLong()
}
