package com.ead.boshi.app.config

import io.github.darkryh.katalyst.ktor.middleware.katalystMiddleware
import io.github.darkryh.katalyst.ktor.middleware.ktInject
import io.ktor.server.application.*
import io.ktor.server.plugins.ratelimit.*
import kotlin.time.Duration.Companion.seconds

/**
 * Install and configure Ktor's RateLimit plugin
 * Protects email API endpoints from abuse
 */
fun Application.installRateLimit() = katalystMiddleware {
    val config by ktInject<RateLimitConfig>()

    if (!config.enabled) {
        return@katalystMiddleware
    }

    install(RateLimit) {
        global {
            rateLimiter(limit = config.requestsPerSecond, refillPeriod = config.refillPeriodSeconds.seconds)
        }

        // Per-route rate limits
        register(RateLimitName("emailSend")) {
            // Email send endpoint: 100 requests per minute
            rateLimiter(limit = config.emailSendLimit, refillPeriod = 60.seconds)
        }

        register(RateLimitName("statusCheck")) {
            // Status check endpoint: 100 requests per minute
            rateLimiter(limit = config.statusCheckLimit, refillPeriod = 60.seconds)
        }
    }
}
