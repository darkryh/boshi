package com.ead.boshi.api.routes

import com.ead.boshi.api.dto.*
import com.ead.boshi.application.usecases.*
import io.github.darkryh.katalyst.ktor.builder.katalystRouting
import io.github.darkryh.katalyst.ktor.extension.ktInject
import io.ktor.http.*
import io.ktor.server.auth.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import kotlinx.serialization.json.Json

fun Route.emailRoutes() = katalystRouting {
    val submitEmail by ktInject<SubmitEmailUseCase>()
    val getStatus by ktInject<GetEmailStatusUseCase>()
    val listEmails by ktInject<ListEmailsUseCase>()
    val getStats by ktInject<GetEmailStatsUseCase>()

    authenticate("api-key") {
        post("/emails") {
            val request = call.receive<SubmitEmailRequest>()
            val result = submitEmail.execute(request.toCommand(call.request.local.remoteHost))
            call.respond(
                HttpStatusCode.Accepted,
                SubmitEmailResponse(
                    messageId = result.messageId,
                    status = result.status,
                    recipients = result.recipients
                )
            )
        }

        post("/emails/send") {
            val request = call.receive<SubmitEmailRequest>()
            val result = submitEmail.execute(request.toCommand(call.request.local.remoteHost))
            call.respond(
                HttpStatusCode.Accepted,
                SubmitEmailResponse(
                    messageId = result.messageId,
                    status = result.status,
                    recipients = result.recipients
                )
            )
        }

        get("/emails") {
            val page = call.request.queryParameters["page"]?.toIntOrNull() ?: 1
            val limit = call.request.queryParameters["limit"]?.toIntOrNull() ?: 20
            call.respond(
                listEmails.execute(page, limit).map {
                    EmailSummaryResponse(
                        messageId = it.messageId,
                        sender = it.sender,
                        subject = it.subject,
                        submittedAtMillis = it.submittedAtMillis,
                        status = it.status,
                        recipients = it.recipients,
                        tagsJson = it.tagsJson
                    )
                }
            )
        }

        get("/emails/stats") {
            val result = getStats.execute()
            call.respond(
                EmailStatsResponse(
                    totalMessages = result.totalMessages,
                    queuedRecipients = result.queuedRecipients,
                    deliveringRecipients = result.deliveringRecipients,
                    deliveredRecipients = result.deliveredRecipients,
                    temporaryFailedRecipients = result.temporaryFailedRecipients,
                    permanentFailedRecipients = result.permanentFailedRecipients
                )
            )
        }

        get("/emails/{messageId}") {
            val result = getStatus.execute(call.parameters["messageId"])
            call.respond(result.toResponse())
        }

        get("/emails/{messageId}/status") {
            val result = getStatus.execute(call.parameters["messageId"])
            call.respond(result.toResponse())
        }
    }
}

private fun SubmitEmailRequest.toCommand(sourceIp: String): SubmitEmailCommand {
    val legacyRecipients = when {
        to.isNotEmpty() -> to
        !recipient.isNullOrBlank() -> listOf(recipient)
        else -> emptyList()
    }
    val normalizedTo = toMailboxes.map { MailboxCommand(it.email, it.name) }.ifEmpty {
        legacyRecipients.map { MailboxCommand(email = it) }
    }
    val fromMailbox = from ?: MailboxRequest(email = requireNotNull(fromEmail) { "from.email is required" })
    return SubmitEmailCommand(
        from = fromMailbox.email,
        fromName = fromMailbox.name,
        to = legacyRecipients,
        toMailboxes = normalizedTo,
        cc = cc.map { MailboxCommand(it.email, it.name) },
        bcc = bcc.map { MailboxCommand(it.email, it.name) },
        replyTo = replyTo.map { MailboxCommand(it.email, it.name) },
        subject = subject,
        html = html,
        text = text,
        headers = headers,
        attachments = attachments.map {
            AttachmentCommand(
                filename = it.filename,
                contentType = it.contentType,
                contentBase64 = it.contentBase64,
                contentId = it.contentId,
                inline = it.inline
            )
        },
        idempotencyKey = idempotencyKey,
        tagsJson = tags?.let { Json.encodeToString(it) },
        metadataJson = metadata?.let { Json.encodeToString(it) },
        sourceIp = sourceIp
    )
}

private fun EmailStatusResult.toResponse(): EmailStatusResponse =
    EmailStatusResponse(
        messageId = messageId,
        status = status,
        recipients = recipients.map {
            RecipientStatusResponse(
                recipient = it.recipient,
                status = it.status,
                attempts = it.attempts,
                nextAttemptAtMillis = it.nextAttemptAtMillis,
                lastErrorKind = it.lastErrorKind,
                lastErrorMessage = it.lastErrorMessage,
                deliveredAtMillis = it.deliveredAtMillis
            )
        }
    )
