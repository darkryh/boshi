package com.ead.boshi.application.ports

import com.ead.boshi.domain.MxRecord

interface MxRecordRepository {
    fun saveAll(records: List<MxRecord>): List<MxRecord>
    fun findValidByDomain(domain: String, nowMillis: Long): List<MxRecord>
    fun deleteExpiredBefore(beforeMillis: Long): Long
}
