package com.ead.boshi.dns.config

import io.github.darkryh.katalyst.config.provider.AutomaticServiceConfigLoader
import io.github.darkryh.katalyst.config.provider.intOrNull
import io.github.darkryh.katalyst.config.provider.stringOrNull
import io.github.darkryh.katalyst.core.config.ConfigProvider
import kotlin.reflect.KClass

data class DnsConfig(
    val servers: List<String> = listOf("8.8.8.8", "1.1.1.1"),
    val lookupTimeoutSeconds: Int = 5,
    val mxCacheTtlSeconds: Int = 86_400
)

object DnsConfigLoader : AutomaticServiceConfigLoader<DnsConfig> {
    override val configType: KClass<DnsConfig> = DnsConfig::class

    override fun loadConfig(provider: ConfigProvider): DnsConfig {
        val serverText = provider.stringOrNull("boshi.dns.servers")
            ?: provider.stringOrNull("dns.servers")
            ?: "8.8.8.8,1.1.1.1"
        return DnsConfig(
            servers = serverText.split(",").map { it.trim() }.filter { it.isNotBlank() },
            lookupTimeoutSeconds = provider.intOrNull("boshi.dns.lookupTimeoutSeconds")
                ?: provider.intOrNull("dns.mxLookupTimeoutSeconds")
                ?: 5,
            mxCacheTtlSeconds = provider.intOrNull("boshi.dns.mxCacheTtlSeconds")
                ?: ((provider.intOrNull("dns.mxCacheHours") ?: 24) * 60 * 60)
        )
    }

    override fun validate(config: DnsConfig) {
        require(config.servers.isNotEmpty()) { "At least one DNS server is required" }
        require(config.lookupTimeoutSeconds > 0) { "DNS lookup timeout must be > 0" }
        require(config.mxCacheTtlSeconds > 0) { "MX cache TTL must be > 0" }
    }
}
