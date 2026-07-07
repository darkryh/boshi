package com.ead.boshi.application.ports

import com.ead.boshi.domain.DeliveryFailureKind
import com.ead.boshi.domain.DeliveryMode
import com.ead.boshi.domain.EmailMessage
import com.ead.boshi.domain.EmailRecipient
import com.ead.boshi.domain.SmtpReply

data class DeliverEmailCommand(
    val message: EmailMessage,
    val recipient: EmailRecipient,
    val attemptNumber: Int
)

data class DeliveryTransportResult(
    val mode: DeliveryMode,
    val success: Boolean,
    val failureKind: DeliveryFailureKind? = null,
    val errorMessage: String? = null,
    val smtpReply: SmtpReply? = null,
    val mxHost: String? = null,
    val mxPriority: Int? = null,
    val port: Int? = null
)

interface MailTransport {
    suspend fun deliver(command: DeliverEmailCommand): DeliveryTransportResult
}
