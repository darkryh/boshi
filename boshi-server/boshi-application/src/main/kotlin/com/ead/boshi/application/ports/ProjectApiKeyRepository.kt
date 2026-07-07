package com.ead.boshi.application.ports

import com.ead.boshi.domain.ProjectApiKey

interface ProjectApiKeyRepository {
    fun save(apiKey: ProjectApiKey): ProjectApiKey
    fun findActiveByHash(keyHash: String): ProjectApiKey?
    fun countActive(): Long
}
