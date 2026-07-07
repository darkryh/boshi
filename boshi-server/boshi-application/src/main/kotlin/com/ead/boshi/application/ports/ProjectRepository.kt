package com.ead.boshi.application.ports

import com.ead.boshi.domain.Project

interface ProjectRepository {
    fun save(project: Project): Project
    fun findByProjectId(projectId: String): Project?
    fun findByProjectKey(projectKey: String): Project?
    fun countActive(): Long
}
