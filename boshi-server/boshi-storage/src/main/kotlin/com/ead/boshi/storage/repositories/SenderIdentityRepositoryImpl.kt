package com.ead.boshi.storage.repositories

import com.ead.boshi.application.ports.SenderIdentityRepository
import com.ead.boshi.domain.SenderIdentity
import com.ead.boshi.domain.SenderIdentityStatus
import com.ead.boshi.storage.mappers.toDomain
import com.ead.boshi.storage.mappers.toRecord
import com.ead.boshi.storage.records.SenderIdentityRecord
import com.ead.boshi.storage.tables.SenderIdentitiesTable
import io.github.darkryh.katalyst.repositories.CrudRepository
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.jdbc.selectAll

class SenderIdentityRepositoryImpl : SenderIdentityRepository, CrudRepository<Long, SenderIdentityRecord> {
    override val table: LongIdTable = SenderIdentitiesTable

    override fun save(identity: SenderIdentity): SenderIdentity =
        save(identity.toRecord()).toDomain()

    override fun findByProjectAndIdentity(projectId: String, domain: String, email: String?): SenderIdentity? =
        SenderIdentitiesTable.selectAll()
            .where {
                val base = (SenderIdentitiesTable.projectId eq projectId) and
                    (SenderIdentitiesTable.domain eq domain)
                if (email == null) {
                    base and SenderIdentitiesTable.email.isNull()
                } else {
                    base and (SenderIdentitiesTable.email eq email.lowercase())
                }
            }
            .limit(1)
            .map(::map)
            .firstOrNull()
            ?.toDomain()

    override fun findActiveByProject(projectId: String): List<SenderIdentity> =
        SenderIdentitiesTable.selectAll()
            .where {
                (SenderIdentitiesTable.projectId eq projectId) and
                    (SenderIdentitiesTable.status eq SenderIdentityStatus.Active.name)
            }
            .map(::map)
            .map { it.toDomain() }
}
