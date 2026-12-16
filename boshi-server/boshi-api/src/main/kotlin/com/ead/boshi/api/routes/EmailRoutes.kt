package com.ead.boshi.api.routes

import com.ead.boshi.api.dto.*
import com.ead.boshi.application.usecases.*
import io.github.darkryh.katalyst.ktor.builder.katalystRouting
import io.github.darkryh.katalyst.ktor.extension.ktInject
import io.ktor.http.*
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import kotlinx.serialization.json.Json

fun Route.emailRoutes() = katalystRouting {
    val submitEmail by ktInject<SubmitEmailUseCase>()
    val getStatus by ktInject<GetEmailStatusUseCase>()
    val listEmails by ktInject<ListEmailsUseCase>()
    val getStats by ktInject<GetEmailStatsUseCase>()
    val createTemplate by ktInject<CreateEmailTemplateUseCase>()
    val createSenderIdentity by ktInject<CreateSenderIdentityUseCase>()
    val activateSenderIdentity by ktInject<ActivateSenderIdentityUseCase>()
    val authenticateApiKey by ktInject<AuthenticateApiKeyUseCase>()
    val authenticateAdminApiKey by ktInject<AuthenticateAdminApiKeyUseCase>()
    val createProject by ktInject<CreateProjectUseCase>()
    val createProjectApiKey by ktInject<CreateProjectApiKeyUseCase>()

    post("/projects") {
        authenticateAdminApiKey.execute(call.bearerToken())
        val request = call.receive<CreateProjectRequest>()
        val result = createProject.execute(
            CreateProjectCommand(
                projectKey = request.projectKey,
                name = request.name
            )
        )
        call.respond(
            HttpStatusCode.Created,
            ProjectResponse(
                projectId = result.projectId,
                projectKey = result.projectKey,
                name = result.name,
                status = result.status
            )
        )
    }

    post("/projects/{projectId}/api-keys") {
        authenticateAdminApiKey.execute(call.bearerToken())
        val projectId = requireNotNull(call.parameters["projectId"]) { "Project ID is required" }
        val request = call.receive<CreateProjectApiKeyRequest>()
        val result = createProjectApiKey.execute(
            CreateProjectApiKeyCommand(
                projectId = projectId,
                name = request.name
            )
        )
        call.respond(
            HttpStatusCode.Created,
            CreatedProjectApiKeyResponse(
                projectId = result.projectId,
                name = result.name,
                key = result.key,
                prefix = result.prefix
            )
        )
    }

    post("/projects/{projectId}/sender-identities/activate") {
        authenticateAdminApiKey.execute(call.bearerToken())
        val projectId = requireNotNull(call.parameters["projectId"]) { "Project ID is required" }
        val request = call.receive<ActivateSenderIdentityRequest>()
        val result = activateSenderIdentity.execute(
            ActivateSenderIdentityCommand(
                projectId = projectId,
                email = request.email,
                domain = request.domain,
                displayName = request.displayName
            )
        )
        call.respond(
            HttpStatusCode.OK,
            SenderIdentityResponse(
                email = result.email,
                domain = result.domain,
                status = result.status
            )
        )
    }

    post("/emails") {
        val project = authenticateApiKey.execute(call.bearerToken())
        if (!com.ead.boshi.application.DeliveryGate.ready) return@post call.respond(HttpStatusCode.ServiceUnavailable)
        val request = call.receive<SubmitEmailRequest>()
        val result = submitEmail.execute(request.toCommand(project.projectId, call.request.local.remoteHost))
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
        val project = authenticateApiKey.execute(call.bearerToken())
        if (!com.ead.boshi.application.DeliveryGate.ready) return@post call.respond(HttpStatusCode.ServiceUnavailable)
        val request = call.receive<SubmitEmailRequest>()
        val result = submitEmail.execute(request.toCommand(project.projectId, call.request.local.remoteHost))
        call.respond(
            HttpStatusCode.Accepted,
            SubmitEmailResponse(
                messageId = result.messageId,
                status = result.status,
                recipients = result.recipients
            )
        )
    }

    post("/templates") {
        val project = authenticateApiKey.execute(call.bearerToken())
        val request = call.receive<CreateEmailTemplateRequest>()
        val result = createTemplate.execute(
            CreateEmailTemplateCommand(
                projectId = project.projectId,
                key = request.key,
                name = request.name,
                description = request.description,
                subject = request.subject,
                html = request.html,
                text = request.text
            )
        )
        call.respond(
            HttpStatusCode.Created,
            EmailTemplateResponse(
                key = result.key,
                version = result.version,
                status = result.status
            )
        )
    }

    post("/sender-identities") {
        val project = authenticateApiKey.execute(call.bearerToken())
        val request = call.receive<CreateSenderIdentityRequest>()
        val result = createSenderIdentity.execute(
            CreateSenderIdentityCommand(
                projectId = project.projectId,
                email = request.email,
                domain = request.domain,
                displayName = request.displayName
            )
        )
        call.respond(
            HttpStatusCode.Created,
            SenderIdentityResponse(
                email = result.email,
                domain = result.domain,
                status = result.status
            )
        )
    }

    get("/emails") {
        val project = authenticateApiKey.execute(call.bearerToken())
        val page = call.request.queryParameters["page"]?.toIntOrNull() ?: 1
        val limit = call.request.queryParameters["limit"]?.toIntOrNull() ?: 20
        call.respond(
            listEmails.execute(project.projectId, page, limit).map {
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
        val project = authenticateApiKey.execute(call.bearerToken())
        val result = getStats.execute(project.projectId)
        call.respond(result.toStatsResponse())
    }

    get("/emails/{messageId}") {
        val project = authenticateApiKey.execute(call.bearerToken())
        val result = getStatus.execute(project.projectId, call.parameters["messageId"])
        call.respond(result.toResponse())
    }

    get("/emails/{messageId}/status") {
        val project = authenticateApiKey.execute(call.bearerToken())
        val result = getStatus.execute(project.projectId, call.parameters["messageId"])
        call.respond(result.toResponse())
    }
}

private fun SubmitEmailRequest.toCommand(projectId: String, sourceIp: String): SubmitEmailCommand {
    return SubmitEmailCommand(
        projectId = projectId,
        from = from.email,
        fromName = from.name,
        to = emptyList(),
        toMailboxes = to.map { MailboxCommand(it.email, it.name) },
        cc = cc.map { MailboxCommand(it.email, it.name) },
        bcc = bcc.map { MailboxCommand(it.email, it.name) },
        replyTo = replyTo.map { MailboxCommand(it.email, it.name) },
        content = content?.let { EmailContentCommand(it.subject, it.html, it.text) },
        template = template?.let { TemplateEmailCommand(it.key, it.variables) },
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

private fun ApplicationCall.bearerToken(): String? =
    request.headers[HttpHeaders.Authorization]
        ?.trim()
        ?.takeIf { it.startsWith("Bearer ", ignoreCase = true) }
        ?.substringAfter(" ")
        ?.trim()

private fun EmailStatsResult.toStatsResponse(): EmailStatsResponse =
    EmailStatsResponse(
        totalMessages = totalMessages,
        queuedRecipients = queuedRecipients,
        deliveringRecipients = deliveringRecipients,
        deliveredRecipients = deliveredRecipients,
        temporaryFailedRecipients = temporaryFailedRecipients,
        permanentFailedRecipients = permanentFailedRecipients
    )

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
