package com.ead.boshi.domain

import kotlin.math.pow

data class RetryPolicy(
    val maxAttempts: Int = 5,
    val initialDelaySeconds: Long = 300,
    val maxDelaySeconds: Long = 86_400,
    val backoffMultiplier: Double = 2.0
) {
    init {
        require(maxAttempts > 0) { "maxAttempts must be > 0" }
        require(initialDelaySeconds > 0) { "initialDelaySeconds must be > 0" }
        require(maxDelaySeconds >= initialDelaySeconds) { "maxDelaySeconds must be >= initialDelaySeconds" }
        require(backoffMultiplier >= 1.0) { "backoffMultiplier must be >= 1.0" }
    }

    fun shouldRetry(nextAttemptNumber: Int, failureKind: DeliveryFailureKind): Boolean {
        if (nextAttemptNumber >= maxAttempts) return false
        return failureKind !in permanentFailures
    }

    fun delayMillis(attemptNumber: Int): Long {
        val multiplier = backoffMultiplier.pow((attemptNumber - 1).coerceAtLeast(0).toDouble())
        val seconds = (initialDelaySeconds * multiplier).toLong().coerceAtMost(maxDelaySeconds)
        return seconds * 1000L
    }

    companion object {
        private val permanentFailures = setOf(
            DeliveryFailureKind.PermanentSmtpFailure,
            DeliveryFailureKind.PolicyRejected,
            DeliveryFailureKind.InvalidRecipient,
            DeliveryFailureKind.AuthenticationFailure,
            DeliveryFailureKind.Suppressed
        )
    }
}
