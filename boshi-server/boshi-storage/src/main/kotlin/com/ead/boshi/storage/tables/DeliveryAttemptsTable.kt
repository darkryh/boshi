package com.ead.boshi.storage.tables

import com.ead.boshi.storage.records.DeliveryAttemptRecord
import io.github.darkryh.katalyst.core.persistence.Table
import io.github.darkryh.katalyst.core.persistence.mapping
import org.jetbrains.exposed.v1.core.dao.id.LongIdTable

object DeliveryAttemptsTable : LongIdTable(DatabaseSchemas.mailTable("delivery_attempts")), Table<Long, DeliveryAttemptRecord> {
    val projectId = varchar("project_id", 128).index()
    val messageId = varchar("message_id", 255).index()
    val recipientId = long("recipient_id").index()
    val attemptNumber = integer("attempt_number")
    val transportMode = varchar("transport_mode", 32)
    val mxHost = varchar("mx_host", 255).nullable()
    val mxPriority = integer("mx_priority").nullable()
    val port = integer("port").nullable()
    val startedAtMillis = long("started_at_millis").index()
    val finishedAtMillis = long("finished_at_millis").index()
    val smtpReplyCode = integer("smtp_reply_code").nullable()
    val smtpReplyText = text("smtp_reply_text").nullable()
    val failureKind = varchar("failure_kind", 64).nullable()
    val resultStatus = varchar("result_status", 64)

    override val mapping = mapping<Long, DeliveryAttemptRecord> {
        generatedId(id, DeliveryAttemptRecord::id)
        field(projectId, DeliveryAttemptRecord::projectId)
        field(messageId, DeliveryAttemptRecord::messageId)
        field(recipientId, DeliveryAttemptRecord::recipientId)
        field(attemptNumber, DeliveryAttemptRecord::attemptNumber)
        field(transportMode, DeliveryAttemptRecord::transportMode)
        field(mxHost, DeliveryAttemptRecord::mxHost)
        field(mxPriority, DeliveryAttemptRecord::mxPriority)
        field(port, DeliveryAttemptRecord::port)
        field(startedAtMillis, DeliveryAttemptRecord::startedAtMillis)
        field(finishedAtMillis, DeliveryAttemptRecord::finishedAtMillis)
        field(smtpReplyCode, DeliveryAttemptRecord::smtpReplyCode)
        field(smtpReplyText, DeliveryAttemptRecord::smtpReplyText)
        field(failureKind, DeliveryAttemptRecord::failureKind)
        field(resultStatus, DeliveryAttemptRecord::resultStatus)

        construct {
            DeliveryAttemptRecord(
                id = this[id],
                projectId = this[projectId],
                messageId = this[messageId],
                recipientId = this[recipientId],
                attemptNumber = this[attemptNumber],
                transportMode = this[transportMode],
                mxHost = this[mxHost],
                mxPriority = this[mxPriority],
                port = this[port],
                startedAtMillis = this[startedAtMillis],
                finishedAtMillis = this[finishedAtMillis],
                smtpReplyCode = this[smtpReplyCode],
                smtpReplyText = this[smtpReplyText],
                failureKind = this[failureKind],
                resultStatus = this[resultStatus]
            )
        }
    }
}
