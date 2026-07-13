package com.ead.boshi.application.config

import com.ead.boshi.domain.DeliveryMode
import com.ead.boshi.domain.RetentionPolicy
import com.ead.boshi.domain.RetryPolicy
import io.github.darkryh.katalyst.config.provider.ConfigBinding
import io.github.darkryh.katalyst.config.provider.intOrNull
import io.github.darkryh.katalyst.config.provider.stringOrNull
import io.github.darkryh.katalyst.core.config.ConfigProvider

/**
 * Delivery pipeline configuration. Uses the [ConfigBinding] escape hatch because the values
 * assemble nested domain objects (retry/retention policies) that declarative binding cannot
 * express.
 */
class DeliveryConfig(provider: ConfigProvider) : ConfigBinding {
    val mode: DeliveryMode = DeliveryMode.DirectMx

    val retryPolicy: RetryPolicy = RetryPolicy(
        maxAttempts = provider.intOrNull("boshi.delivery.maxAttempts") ?: 5,
        initialDelaySeconds = (provider.intOrNull("boshi.delivery.initialRetryDelaySeconds") ?: 300).toLong(),
        maxDelaySeconds = (provider.intOrNull("boshi.delivery.maxRetryDelaySeconds") ?: 86_400).toLong(),
        backoffMultiplier = provider.stringOrNull("boshi.delivery.backoffMultiplier")?.toDoubleOrNull() ?: 2.0
    )

    val retentionPolicy: RetentionPolicy = RetentionPolicy(
        messageBodyDays = provider.intOrNull("boshi.retention.messageBodyDays") ?: 14,
        deliveryAttemptDays = provider.intOrNull("boshi.retention.deliveryAttemptDays") ?: 90,
        terminalRecipientDays = provider.intOrNull("boshi.retention.terminalRecipientDays")
            ?: provider.intOrNull("boshi.retention.permanentlyFailedDays")
            ?: 30
    )

    val batchSize: Int = provider.intOrNull("boshi.delivery.batchSize") ?: 100
    val leaseSeconds: Int = provider.intOrNull("boshi.delivery.leaseSeconds") ?: 300
    val perDomainTemporaryFailureThreshold: Int =
        provider.intOrNull("boshi.delivery.perDomainTemporaryFailureThreshold") ?: 5
    val perDomainTemporaryFailurePauseSeconds: Int =
        provider.intOrNull("boshi.delivery.perDomainTemporaryFailurePauseSeconds") ?: 900

    init {
        require(batchSize > 0) { "boshi.delivery.batchSize must be > 0" }
        require(leaseSeconds > 0) { "boshi.delivery.leaseSeconds must be > 0" }
        require(perDomainTemporaryFailureThreshold > 0) {
            "boshi.delivery.perDomainTemporaryFailureThreshold must be > 0"
        }
        require(perDomainTemporaryFailurePauseSeconds > 0) {
            "boshi.delivery.perDomainTemporaryFailurePauseSeconds must be > 0"
        }
    }
}
