package com.ead.boshi.storage.repositories

import com.ead.boshi.application.ports.DomainDeliveryStateRepository
import com.ead.boshi.domain.DomainDeliveryState
import com.ead.boshi.storage.mappers.toDomain
import com.ead.boshi.storage.mappers.toRecord
import com.ead.boshi.storage.records.DomainDeliveryStateRecord
import com.ead.boshi.storage.tables.DomainDeliveryStatesTable
import io.github.darkryh.katalyst.core.component.Component
import io.github.darkryh.katalyst.repositories.CrudRepository
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.selectAll

class DomainDeliveryStateRecordRepository : CrudRepository<Long, DomainDeliveryStateRecord> {
    override val table: LongIdTable = DomainDeliveryStatesTable
}

class DomainDeliveryStateRepositoryImpl(
    private val recordRepository: DomainDeliveryStateRecordRepository
) : DomainDeliveryStateRepository, Component {
    override fun save(state: DomainDeliveryState): DomainDeliveryState {
        val normalized = state.domain.lowercase()
        val existing = state.id?.let { state } ?: findByProjectAndDomain(state.projectId, normalized)
        return recordRepository.save(state.copy(id = existing?.id, domain = normalized).toRecord()).toDomain()
    }

    override fun findByDomain(domain: String): DomainDeliveryState? =
        DomainDeliveryStatesTable.selectAll()
            .where { DomainDeliveryStatesTable.domain eq domain.lowercase() }
            .limit(1)
            .firstOrNull()
            ?.let(recordRepository::map)
            ?.toDomain()

    override fun findByProjectAndDomain(projectId: String, domain: String): DomainDeliveryState? =
        DomainDeliveryStatesTable.selectAll()
            .where {
                (DomainDeliveryStatesTable.projectId eq projectId) and
                    (DomainDeliveryStatesTable.domain eq domain.lowercase())
            }
            .limit(1)
            .firstOrNull()
            ?.let(recordRepository::map)
            ?.toDomain()
}
