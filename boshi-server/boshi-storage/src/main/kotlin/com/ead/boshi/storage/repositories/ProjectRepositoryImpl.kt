package com.ead.boshi.storage.repositories

import com.ead.boshi.application.ports.ProjectRepository
import com.ead.boshi.domain.Project
import com.ead.boshi.domain.ProjectStatus
import com.ead.boshi.storage.mappers.toDomain
import com.ead.boshi.storage.mappers.toRecord
import com.ead.boshi.storage.records.ProjectRecord
import com.ead.boshi.storage.tables.ProjectsTable
import io.github.darkryh.katalyst.repositories.CrudRepository
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.selectAll

class ProjectRepositoryImpl : ProjectRepository, CrudRepository<Long, ProjectRecord> {
    override val table: LongIdTable = ProjectsTable

    override fun save(project: Project): Project =
        save(project.toRecord()).toDomain()

    override fun findByProjectId(projectId: String): Project? =
        ProjectsTable.selectAll()
            .where { ProjectsTable.projectId eq projectId }
            .limit(1)
            .firstOrNull()
            ?.let(::map)
            ?.toDomain()

    override fun findByProjectKey(projectKey: String): Project? =
        ProjectsTable.selectAll()
            .where { ProjectsTable.projectKey eq projectKey }
            .limit(1)
            .firstOrNull()
            ?.let(::map)
            ?.toDomain()

    override fun countActive(): Long =
        ProjectsTable.selectAll()
            .where { ProjectsTable.status eq ProjectStatus.Active.name }
            .count()
}
