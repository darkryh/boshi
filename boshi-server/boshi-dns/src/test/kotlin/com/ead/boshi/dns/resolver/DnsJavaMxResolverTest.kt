package com.ead.boshi.dns.resolver

import com.ead.boshi.application.ports.Clock
import com.ead.boshi.application.ports.MxRecordRepository
import com.ead.boshi.dns.config.DnsConfig
import com.ead.boshi.domain.DnsResolutionException
import com.ead.boshi.domain.MxRecord
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class DnsJavaMxResolverTest {
    private val clock = object : Clock {
        override fun nowMillis(): Long = 1_000L
    }

    @Test
    fun `valid cache hit avoids lookup`() {
        val repo = FakeMxRepo(cached = listOf(
            MxRecord(domain = "example.com", host = "cached.example.com", priority = 10, resolvedAtMillis = 1L, expiresAtMillis = 10_000L)
        ))
        val lookup = FakeLookupClient()
        val resolver = DnsJavaMxResolver(DnsConfig(mxCacheTtlSeconds = 60), repo, clock, lookup)

        val result = runBlocking { resolver.resolve("Example.COM") }

        assertEquals(listOf("cached.example.com"), result.map { it.host })
        assertEquals(0, lookup.calls)
    }

    @Test
    fun `cache miss performs lookup and saves records with ttl`() {
        val repo = FakeMxRepo()
        val lookup = FakeLookupClient(listOf(
            MxLookupResult("mx2.example.com", 20),
            MxLookupResult("mx1.example.com", 10)
        ))
        val resolver = DnsJavaMxResolver(DnsConfig(mxCacheTtlSeconds = 60), repo, clock, lookup)

        val result = runBlocking { resolver.resolve("example.com") }

        assertEquals(listOf("mx1.example.com", "mx2.example.com"), result.map { it.host })
        assertEquals(1, lookup.calls)
        assertEquals(61_000L, repo.saved.single { it.host == "mx1.example.com" }.expiresAtMillis)
    }

    @Test
    fun `blank domain and empty lookup fail explicitly`() {
        val resolver = DnsJavaMxResolver(DnsConfig(), FakeMxRepo(), clock, FakeLookupClient(emptyList()))

        assertThrows(DnsResolutionException::class.java) { runBlocking { resolver.resolve("") } }
        assertThrows(DnsResolutionException::class.java) { runBlocking { resolver.resolve("example.com") } }
    }
}

private class FakeMxRepo(
    private val cached: List<MxRecord> = emptyList()
) : MxRecordRepository {
    val saved = mutableListOf<MxRecord>()
    override suspend fun saveAll(records: List<MxRecord>): List<MxRecord> {
        saved += records
        return records
    }
    override suspend fun findValidByDomain(domain: String, nowMillis: Long): List<MxRecord> =
        cached.filter { it.domain == domain && it.expiresAtMillis > nowMillis }.sortedBy { it.priority }
    override suspend fun deleteExpiredBefore(beforeMillis: Long): Long = 0
}

private class FakeLookupClient(
    private val results: List<MxLookupResult> = emptyList()
) : MxLookupClient {
    var calls = 0
    override fun lookup(domain: String): List<MxLookupResult> {
        calls += 1
        return results
    }
}
