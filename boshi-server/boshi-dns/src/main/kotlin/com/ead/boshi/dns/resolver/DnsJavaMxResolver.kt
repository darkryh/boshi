package com.ead.boshi.dns.resolver

import com.ead.boshi.application.ports.Clock
import com.ead.boshi.application.ports.MxRecordRepository
import com.ead.boshi.application.ports.MxResolver
import com.ead.boshi.dns.config.DnsConfig
import com.ead.boshi.domain.DnsResolutionException
import com.ead.boshi.domain.MxRecord
import io.github.darkryh.katalyst.core.component.Component

class DnsJavaMxResolver(
    private val dnsConfig: DnsConfig,
    private val mxRecordRepository: MxRecordRepository,
    private val clock: Clock,
    private val lookupClient: MxLookupClient
) : MxResolver, Component {
    override suspend fun resolve(domain: String): List<MxRecord> {
        val normalized = domain.trim().lowercase()
        if (normalized.isBlank()) throw DnsResolutionException("Domain cannot be blank")

        val now = clock.nowMillis()
        val cached = mxRecordRepository.findValidByDomain(normalized, now)
        if (cached.isNotEmpty()) return cached

        val resolved = resolveFresh(normalized, now)
        return mxRecordRepository.saveAll(resolved)
    }

    private fun resolveFresh(domain: String, now: Long): List<MxRecord> {
        val answers = lookupClient.lookup(domain)
        if (answers.isEmpty()) throw DnsResolutionException("No MX records found for $domain")
        val expiresAt = now + dnsConfig.mxCacheTtlSeconds * 1000L
        return answers.map {
            MxRecord(
                domain = domain,
                host = it.host,
                priority = it.priority,
                resolvedAtMillis = now,
                expiresAtMillis = expiresAt
            )
        }.sortedBy { it.priority }
    }
}
