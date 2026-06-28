package com.ead.boshi.application.config

import com.ead.boshi.domain.DeliveryMode
import com.ead.boshi.domain.RetentionPolicy
import com.ead.boshi.domain.RetryPolicy
import io.github.darkryh.katalyst.config.provider.AutomaticServiceConfigLoader
import io.github.darkryh.katalyst.config.provider.intOrNull
import io.github.darkryh.katalyst.config.provider.stringOrNull
import io.github.darkryh.katalyst.core.config.ConfigProvider
import kotlin.reflect.KClass

data class DeliveryConfig(
    val mode: DeliveryMode = DeliveryMode.DirectMx,
    val retryPolicy: RetryPolicy = RetryPolicy(),
    val retentionPolicy: RetentionPolicy = RetentionPolicy(),
    val batchSize: Int = 100
)

object DeliveryConfigLoader : AutomaticServiceConfigLoader<DeliveryConfig> {
    override val configType: KClass<DeliveryConfig> = DeliveryConfig::class

    override fun loadConfig(provider: ConfigProvider): DeliveryConfig {
        return DeliveryConfig(
            mode = DeliveryMode.DirectMx,
            retryPolicy = RetryPolicy(
                maxAttempts = provider.intOrNull("boshi.delivery.maxAttempts") ?: 5,
                initialDelaySeconds = (provider.intOrNull("boshi.delivery.initialRetryDelaySeconds") ?: 300).toLong(),
                maxDelaySeconds = (provider.intOrNull("boshi.delivery.maxRetryDelaySeconds") ?: 86_400).toLong(),
                backoffMultiplier = provider.stringOrNull("boshi.delivery.backoffMultiplier")?.toDoubleOrNull() ?: 2.0
            ),
            retentionPolicy = RetentionPolicy(
                messageBodyDays = provider.intOrNull("boshi.retention.messageBodyDays") ?: 14,
                deliveryAttemptDays = provider.intOrNull("boshi.retention.deliveryAttemptDays") ?: 90,
                permanentlyFailedDays = provider.intOrNull("boshi.retention.permanentlyFailedDays") ?: 30
            ),
            batchSize = provider.intOrNull("boshi.delivery.batchSize") ?: 100
        )
    }

    override fun validate(config: DeliveryConfig) {
        require(config.batchSize > 0) { "boshi.delivery.batchSize must be > 0" }
    }
}
