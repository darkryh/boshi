package com.ead.boshi.dns.config

import io.github.darkryh.katalyst.config.provider.ConfigKey
import io.github.darkryh.katalyst.config.provider.ConfigPrefix

/**
 * DNS resolution configuration, bound from the boshi.dns.* YAML keys.
 *
 * [servers] is the raw comma-separated value (declarative binding supports scalars only);
 * consumers read the parsed [serverList].
 */
@ConfigPrefix("boshi.dns")
data class DnsConfig(
    val servers: String = "8.8.8.8,1.1.1.1",
    @ConfigKey("boshi.dns.lookupTimeoutSeconds") val lookupTimeoutSeconds: Int = 5,
    @ConfigKey("boshi.dns.mxCacheTtlSeconds") val mxCacheTtlSeconds: Int = 86_400
) {
    val serverList: List<String> = servers.split(",").map { it.trim() }.filter { it.isNotBlank() }

    init {
        require(serverList.isNotEmpty()) { "At least one DNS server is required" }
        require(lookupTimeoutSeconds > 0) { "DNS lookup timeout must be > 0" }
        require(mxCacheTtlSeconds > 0) { "MX cache TTL must be > 0" }
    }
}
