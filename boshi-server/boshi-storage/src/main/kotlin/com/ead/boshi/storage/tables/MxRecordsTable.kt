package com.ead.boshi.storage.tables

import com.ead.boshi.storage.records.MxRecordRecord
import io.github.darkryh.katalyst.core.persistence.Table
import io.github.darkryh.katalyst.core.persistence.mapping
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable

object MxRecordsTable : LongIdTable(DatabaseSchemas.mailTable("mx_records")), Table<Long, MxRecordRecord> {
    val domain = varchar("domain", 255).index()
    val host = varchar("host", 255)
    val priority = integer("priority")
    val resolvedAtMillis = long("resolved_at_millis")
    val expiresAtMillis = long("expires_at_millis").index()
    val failedAttempts = integer("failed_attempts").default(0)
    val lastFailedAtMillis = long("last_failed_at_millis").nullable()

    init {
        index(true, domain, host)
    }

    override val mapping = mapping<Long, MxRecordRecord> {
        generatedId(id, MxRecordRecord::id)
        field(domain, MxRecordRecord::domain)
        field(host, MxRecordRecord::host)
        field(priority, MxRecordRecord::priority)
        field(resolvedAtMillis, MxRecordRecord::resolvedAtMillis)
        field(expiresAtMillis, MxRecordRecord::expiresAtMillis)
        field(failedAttempts, MxRecordRecord::failedAttempts)
        field(lastFailedAtMillis, MxRecordRecord::lastFailedAtMillis)

        construct {
            MxRecordRecord(
                id = this[id],
                domain = this[domain],
                host = this[host],
                priority = this[priority],
                resolvedAtMillis = this[resolvedAtMillis],
                expiresAtMillis = this[expiresAtMillis],
                failedAttempts = this[failedAttempts],
                lastFailedAtMillis = this[lastFailedAtMillis]
            )
        }
    }
}
