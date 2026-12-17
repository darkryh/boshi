package com.ead.boshi.api.errors

import com.ead.boshi.domain.BoshiDomainException
import com.ead.boshi.domain.IdempotencyKeyReusedException
import com.ead.boshi.domain.InvalidEmailAddressException
import com.ead.boshi.domain.MessageIdRequiredException
import com.ead.boshi.domain.MessageNotFoundException
import com.ead.boshi.domain.SenderDomainNotVerifiedException
import com.ead.boshi.domain.UnauthorizedAdminApiKeyException
import com.ead.boshi.domain.UnauthorizedApiKeyException
import io.github.darkryh.katalyst.ktor.builder.katalystExceptionHandler
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.request.ContentTransformationException
import io.ktor.server.response.respond
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.MissingFieldException
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

fun Application.apiExceptionHandler() = katalystExceptionHandler {
    exception<InvalidEmailAddressException> { call, exception ->
        call.respond(HttpStatusCode.BadRequest, error("INVALID_EMAIL", exception.message))
    }

    exception<IllegalArgumentException> { call, exception ->
        call.respond(HttpStatusCode.BadRequest, error("INVALID_REQUEST", exception.message))
    }

    exception<MessageIdRequiredException> { call, exception ->
        call.respond(HttpStatusCode.BadRequest, error("MESSAGE_ID_REQUIRED", exception.message))
    }

    exception<MessageNotFoundException> { call, exception ->
        call.respond(HttpStatusCode.NotFound, error("MESSAGE_NOT_FOUND", exception.message))
    }

    exception<UnauthorizedApiKeyException> { call, exception ->
        call.respond(HttpStatusCode.Unauthorized, error("UNAUTHORIZED", exception.message))
    }

    exception<UnauthorizedAdminApiKeyException> { call, exception ->
        call.respond(HttpStatusCode.Unauthorized, error("UNAUTHORIZED_ADMIN", exception.message))
    }

    exception<SenderDomainNotVerifiedException> { call, exception ->
        call.respond(HttpStatusCode.BadRequest, error("SENDER_DOMAIN_NOT_VERIFIED", exception.message))
    }

    exception<IdempotencyKeyReusedException> { call, exception ->
        call.respond(HttpStatusCode.Conflict, error("IDEMPOTENCY_KEY_REUSED", exception.message))
    }

    // A body that isn't valid JSON, or doesn't fit the route's fields, is the client's mistake.
    exception<BadRequestException> { call, exception ->
        call.respond(HttpStatusCode.BadRequest, error("INVALID_REQUEST", exception.describeBody()))
    }

    exception<ContentTransformationException> { call, exception ->
        call.respond(HttpStatusCode.BadRequest, error("INVALID_REQUEST", exception.describeBody()))
    }

    exception<BoshiDomainException> { call, exception ->
        call.respond(HttpStatusCode.BadRequest, error("DOMAIN_ERROR", exception.message))
    }

    exception<Exception> { call, _ ->
        call.respond(HttpStatusCode.InternalServerError, error("INTERNAL_ERROR", "Internal server error"))
    }
}

@OptIn(ExperimentalSerializationApi::class)
private fun Throwable.describeBody(): String {
    val missing = generateSequence(this) { it.cause }
        .filterIsInstance<MissingFieldException>()
        .firstOrNull()
        ?.missingFields
    return if (missing.isNullOrEmpty()) {
        "Request body is not valid JSON for this request"
    } else {
        "Request body is missing required fields: ${missing.joinToString(", ")}"
    }
}

private fun error(code: String, message: String?) = buildJsonObject {
    put("code", code)
    put("error", message ?: code)
}
