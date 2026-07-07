package com.ead.boshi.app.config

import io.github.darkryh.katalyst.config.provider.ConfigKey
import io.github.darkryh.katalyst.config.provider.ConfigPrefix

/**
 * Rate limiting configuration for API endpoints, bound from the rateLimit.* YAML keys.
 */
@ConfigPrefix("rateLimit")
data class RateLimitConfig(
    val enabled: Boolean = true,
    @ConfigKey("rateLimit.requestsPerSecond") val requestsPerSecond: Int = 10,
    @ConfigKey("rateLimit.refillPeriodSeconds") val refillPeriodSeconds: Int = 1,
    @ConfigKey("rateLimit.emailSendLimit") val emailSendLimit: Int = 100,
    @ConfigKey("rateLimit.statusCheckLimit") val statusCheckLimit: Int = 100
) {
    init {
        require(requestsPerSecond > 0) { "requestsPerSecond must be > 0" }
        require(refillPeriodSeconds > 0) { "refillPeriodSeconds must be > 0" }
        require(emailSendLimit > 0) { "emailSendLimit must be > 0" }
        require(statusCheckLimit > 0) { "statusCheckLimit must be > 0" }
    }
}
