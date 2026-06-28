package com.ead.boshi.application.usecases

import com.ead.boshi.application.config.DeliveryConfig
import com.ead.boshi.application.ports.Clock
import com.ead.boshi.application.ports.DeliveryAttemptRepository
import com.ead.boshi.application.ports.EmailMessageRepository
import com.ead.boshi.application.ports.EmailRecipientRepository
import com.ead.boshi.application.ports.MxRecordRepository
import io.github.darkryh.katalyst.core.component.Service

data class CleanupResult(
    val expiredMessages: Long,
    val expiredAttempts: Long,
    val expiredPermanentFailures: Long,
    val expiredMxRecords: Long
)

class CleanupExpiredDataUseCase(
    private val deliveryConfig: DeliveryConfig,
    private val messageRepository: EmailMessageRepository,
    private val recipientRepository: EmailRecipientRepository,
    private val attemptRepository: DeliveryAttemptRepository,
    private val mxRecordRepository: MxRecordRepository,
    private val clock: Clock
) : Service {
    suspend fun execute(): CleanupResult = transactionManager.transaction {
        val now = clock.nowMillis()
        val retention = deliveryConfig.retentionPolicy
        CleanupResult(
            expiredMessages = messageRepository.deleteExpiredBefore(now - retention.messageBodyDays.daysToMillis()),
            expiredAttempts = attemptRepository.deleteFinishedBefore(now - retention.deliveryAttemptDays.daysToMillis()),
            expiredPermanentFailures = recipientRepository.deletePermanentlyFailedBefore(now - retention.permanentlyFailedDays.daysToMillis()),
            expiredMxRecords = mxRecordRepository.deleteExpiredBefore(now)
        )
    }

    private fun Int.daysToMillis(): Long = this.toLong() * 24L * 60L * 60L * 1000L
}
