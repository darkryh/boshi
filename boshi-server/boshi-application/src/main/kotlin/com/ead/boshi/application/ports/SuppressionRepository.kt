package com.ead.boshi.application.ports

import com.ead.boshi.domain.EmailAddress
import com.ead.boshi.domain.SuppressionEntry

interface SuppressionRepository {
    fun save(entry: SuppressionEntry): SuppressionEntry
    fun findActiveByEmail(email: EmailAddress, nowMillis: Long): SuppressionEntry?
    fun findActiveByProjectAndEmail(projectId: String, email: EmailAddress, nowMillis: Long): SuppressionEntry?
}
