package com.ead.boshi.storage.repositories

import com.ead.boshi.application.ports.ProjectApiKeyRepository
import com.ead.boshi.domain.ApiKeyStatus
import com.ead.boshi.domain.ProjectApiKey
import com.ead.boshi.storage.mappers.toDomain
import com.ead.boshi.storage.mappers.toRecord
import com.ead.boshi.storage.records.ProjectApiKeyRecord
import com.ead.boshi.storage.tables.ProjectApiKeysTable
import io.github.darkryh.katalyst.repositories.CrudRepository
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.selectAll

class ProjectApiKeyRepositoryImpl : ProjectApiKeyRepository, CrudRepository<Long, ProjectApiKeyRecord> {
    override val table: LongIdTable = ProjectApiKeysTable

    override fun save(apiKey: ProjectApiKey): ProjectApiKey =
        save(apiKey.toRecord()).toDomain()

    override fun findActiveByHash(keyHash: String): ProjectApiKey? =
        ProjectApiKeysTable.selectAll()
            .where {
                (ProjectApiKeysTable.keyHash eq keyHash) and
                    (ProjectApiKeysTable.status eq ApiKeyStatus.Active.name)
            }
            .limit(1)
            .firstOrNull()
            ?.let(::map)
            ?.toDomain()

    override fun countActive(): Long =
        ProjectApiKeysTable.selectAll()
            .where { ProjectApiKeysTable.status eq ApiKeyStatus.Active.name }
            .count()
}
