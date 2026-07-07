package com.ead.boshi.application.ports

import com.ead.boshi.domain.EmailAddress
import com.ead.boshi.domain.SenderIdentity

interface SenderIdentityRepository {
    fun save(identity: SenderIdentity): SenderIdentity
    fun findByProjectAndIdentity(projectId: String, domain: String, email: String? = null): SenderIdentity?
    fun findActiveByProject(projectId: String): List<SenderIdentity>
    fun isAuthorized(projectId: String, sender: EmailAddress): Boolean =
        findActiveByProject(projectId).any { it.authorizes(sender) }
}
