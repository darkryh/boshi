package com.ead.boshi.dns.resolver

import com.ead.boshi.dns.config.DnsConfig
import com.ead.boshi.domain.DnsResolutionException
import io.github.darkryh.katalyst.core.component.Component
import org.slf4j.LoggerFactory
import org.xbill.DNS.Lookup
import org.xbill.DNS.MXRecord
import org.xbill.DNS.Resolver
import org.xbill.DNS.SimpleResolver
import org.xbill.DNS.TextParseException
import org.xbill.DNS.Type
import java.time.Duration

data class MxLookupResult(
    val host: String,
    val priority: Int
)

interface MxLookupClient {
    fun lookup(domain: String): List<MxLookupResult>
}

class DnsJavaMxLookupClient(
    private val dnsConfig: DnsConfig
) : MxLookupClient, Component {
    private val logger = LoggerFactory.getLogger(this::class.java)

    override fun lookup(domain: String): List<MxLookupResult> {
        var lastError: Throwable? = null
        for (resolver in buildResolvers()) {
            try {
                val records = resolveWithResolver(domain, resolver)
                if (records.isNotEmpty()) return records
            } catch (error: Throwable) {
                lastError = error
                logger.warn("MX lookup failed for {} through {}: {}", domain, resolverAddress(resolver), error.message)
            }
        }
        throw DnsResolutionException("Failed to resolve MX records for $domain", lastError)
    }

    private fun buildResolvers(): List<Resolver> =
        dnsConfig.serverList.flatMap { host ->
            listOf(false, true).mapNotNull { tcp ->
                runCatching {
                    SimpleResolver(host).apply {
                        this.tcp = tcp
                        timeout = Duration.ofSeconds(dnsConfig.lookupTimeoutSeconds.toLong())
                    }
                }.getOrNull()
            }
        }

    private fun resolveWithResolver(domain: String, resolver: Resolver): List<MxLookupResult> {
        val result = try {
            Lookup(domain, Type.MX).apply { setResolver(resolver) }.run()
        } catch (error: TextParseException) {
            throw DnsResolutionException("Invalid domain: $domain", error)
        }

        val answers = result?.filterIsInstance<MXRecord>().orEmpty()
        if (answers.isEmpty()) throw DnsResolutionException("No MX records found for $domain")

        return answers.map {
            MxLookupResult(
                host = it.target.toString(true),
                priority = it.priority
            )
        }.sortedBy { it.priority }
    }

    private fun resolverAddress(resolver: Resolver): String =
        runCatching { (resolver as? SimpleResolver)?.address?.hostString ?: "unknown" }.getOrElse { "unknown" }
}
