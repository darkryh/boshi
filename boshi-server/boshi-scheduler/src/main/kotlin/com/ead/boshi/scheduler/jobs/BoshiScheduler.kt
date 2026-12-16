package com.ead.boshi.scheduler.jobs

import com.ead.boshi.application.usecases.CleanupExpiredDataUseCase
import com.ead.boshi.application.usecases.ProcessQueuedDeliveriesUseCase
import com.ead.boshi.application.usecases.RetryFailedDeliveriesUseCase
import com.ead.boshi.scheduler.health.SchedulerRuntimeStatus
import io.github.darkryh.katalyst.core.component.Service
import io.github.darkryh.katalyst.scheduler.extension.requireScheduler
import org.slf4j.LoggerFactory

class BoshiScheduler(
    private val processQueuedDeliveries: ProcessQueuedDeliveriesUseCase,
    private val retryFailedDeliveries: RetryFailedDeliveriesUseCase,
    private val cleanupExpiredData: CleanupExpiredDataUseCase,
    private val runtimeStatus: SchedulerRuntimeStatus
) : Service {
    private val logger = LoggerFactory.getLogger(this::class.java)
    private val scheduler = requireScheduler()

    fun deliveryJobs() = scheduler.jobs {
        cron("boshi.scheduler.delivery.queued", "*/20 * * * * ?") {
            monitored("boshi.scheduler.delivery.queued") {
                if (!com.ead.boshi.application.DeliveryGate.ready) return@monitored
                val result = processQueuedDeliveries.execute()
                logger.info("Queued delivery job completed: {}", result)
            }
        }

        cron("boshi.scheduler.delivery.retry", "0 * * * * ?") {
            monitored("boshi.scheduler.delivery.retry") {
                if (!com.ead.boshi.application.DeliveryGate.ready) return@monitored
                val result = retryFailedDeliveries.execute()
                logger.info("Retry delivery job completed: {}", result)
            }
        }

        cron("boshi.scheduler.cleanup", "0 0 2 * * ?") {
            monitored("boshi.scheduler.cleanup") {
                val result = cleanupExpiredData.execute()
                logger.info("Cleanup job completed: {}", result)
            }
        }
    }

    private suspend fun monitored(job: String, block: suspend () -> Unit) {
        try {
            block()
            runtimeStatus.recordSuccess(job)
        } catch (error: Throwable) {
            runtimeStatus.recordFailure(job, error)
            throw error
        }
    }
}
