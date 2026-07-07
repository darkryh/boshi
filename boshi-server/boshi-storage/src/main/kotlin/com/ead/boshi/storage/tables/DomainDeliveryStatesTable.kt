package com.ead.boshi.storage.tables

import com.ead.boshi.storage.records.DomainDeliveryStateRecord
import io.github.darkryh.katalyst.core.persistence.Table
import io.github.darkryh.katalyst.core.persistence.mapping
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable

object DomainDeliveryStatesTable : LongIdTable(
    DatabaseSchemas.mailTable("domain_delivery_states")
), Table<Long, DomainDeliveryStateRecord> {
    val projectId = varchar("project_id", 128).index()
    val domain = varchar("domain", 255).index()
    val status = varchar("status", 64).index()
    val consecutiveTemporaryFailures = integer("consecutive_temporary_failures")
    val consecutivePermanentFailures = integer("consecutive_permanent_failures")
    val lastSuccessAtMillis = long("last_success_at_millis").nullable()
    val lastFailureAtMillis = long("last_failure_at_millis").nullable()
    val pausedUntilMillis = long("paused_until_millis").nullable().index()
    val updatedAtMillis = long("updated_at_millis").index()

    init {
        uniqueIndex(projectId, domain)
    }

    override val mapping = mapping<Long, DomainDeliveryStateRecord> {
        generatedId(id, DomainDeliveryStateRecord::id)
        field(projectId, DomainDeliveryStateRecord::projectId)
        field(domain, DomainDeliveryStateRecord::domain)
        field(status, DomainDeliveryStateRecord::status)
        field(consecutiveTemporaryFailures, DomainDeliveryStateRecord::consecutiveTemporaryFailures)
        field(consecutivePermanentFailures, DomainDeliveryStateRecord::consecutivePermanentFailures)
        field(lastSuccessAtMillis, DomainDeliveryStateRecord::lastSuccessAtMillis)
        field(lastFailureAtMillis, DomainDeliveryStateRecord::lastFailureAtMillis)
        field(pausedUntilMillis, DomainDeliveryStateRecord::pausedUntilMillis)
        field(updatedAtMillis, DomainDeliveryStateRecord::updatedAtMillis)

        construct {
            DomainDeliveryStateRecord(
                id = this[id],
                projectId = this[projectId],
                domain = this[domain],
                status = this[status],
                consecutiveTemporaryFailures = this[consecutiveTemporaryFailures],
                consecutivePermanentFailures = this[consecutivePermanentFailures],
                lastSuccessAtMillis = this[lastSuccessAtMillis],
                lastFailureAtMillis = this[lastFailureAtMillis],
                pausedUntilMillis = this[pausedUntilMillis],
                updatedAtMillis = this[updatedAtMillis]
            )
        }
    }
}
