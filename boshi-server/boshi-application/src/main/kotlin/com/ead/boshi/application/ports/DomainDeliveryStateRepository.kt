package com.ead.boshi.application.ports

import com.ead.boshi.domain.DomainDeliveryState

interface DomainDeliveryStateRepository {
    fun save(state: DomainDeliveryState): DomainDeliveryState
    fun findByDomain(domain: String): DomainDeliveryState?
    fun findByProjectAndDomain(projectId: String, domain: String): DomainDeliveryState?
}
