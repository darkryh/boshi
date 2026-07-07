package com.ead.boshi.application.ports

import com.ead.boshi.domain.MxRecord

/**
 * MX cache persistence. Implementations own their transaction boundary (suspend),
 * because the resolver runs outside any caller transaction during delivery.
 */
interface MxRecordRepository {
    suspend fun saveAll(records: List<MxRecord>): List<MxRecord>
    suspend fun findValidByDomain(domain: String, nowMillis: Long): List<MxRecord>
    suspend fun deleteExpiredBefore(beforeMillis: Long): Long
}
