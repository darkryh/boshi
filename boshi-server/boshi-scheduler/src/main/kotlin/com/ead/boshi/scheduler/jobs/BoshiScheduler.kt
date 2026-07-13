package com.ead.boshi.scheduler.jobs

import com.ead.boshi.application.usecases.CleanupExpiredDataUseCase
import com.ead.boshi.application.usecases.ProcessQueuedDeliveriesUseCase
import com.ead.boshi.application.usecases.RetryFailedDeliveriesUseCase
import io.github.darkryh.katalyst.core.component.Service
import io.github.darkryh.katalyst.scheduler.extension.requireScheduler
import org.slf4j.LoggerFactory

class BoshiScheduler(
    private val processQueuedDeliveries: ProcessQueuedDeliveriesUseCase,
    private val retryFailedDeliveries: RetryFailedDeliveriesUseCase,
    private val cleanupExpiredData: CleanupExpiredDataUseCase
) : Service {
    private val logger = LoggerFactory.getLogger(this::class.java)
    private val scheduler = requireScheduler()

    fun deliveryJobs() = scheduler.jobs {
        cron("boshi.scheduler.delivery.queued", "*/20 * * * * ?") {
            val result = processQueuedDeliveries.execute()
            logger.info("Queued delivery job completed: {}", result)
        }

        cron("boshi.scheduler.delivery.retry", "0 * * * * ?") {
            val result = retryFailedDeliveries.execute()
            logger.info("Retry delivery job completed: {}", result)
        }

        cron("boshi.scheduler.cleanup", "0 0 2 * * ?") {
            val result = cleanupExpiredData.execute()
            logger.info("Cleanup job completed: {}", result)
        }
    }
}
