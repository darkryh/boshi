package com.ead.boshi.application.ports

import com.ead.boshi.domain.DeliveryAttempt
import com.ead.boshi.domain.MessageId

interface DeliveryAttemptRepository {
    fun save(attempt: DeliveryAttempt): DeliveryAttempt
    fun findByMessageId(messageId: MessageId): List<DeliveryAttempt>
    fun deleteFinishedBefore(beforeMillis: Long): Long
}
