package com.ead.boshi.api.errors

import com.ead.boshi.domain.BoshiDomainException
import com.ead.boshi.domain.InvalidEmailAddressException
import com.ead.boshi.domain.MessageIdRequiredException
import com.ead.boshi.domain.MessageNotFoundException
import com.ead.boshi.domain.SenderDomainNotVerifiedException
import com.ead.boshi.domain.UnauthorizedAdminApiKeyException
import com.ead.boshi.domain.UnauthorizedApiKeyException
import io.github.darkryh.katalyst.ktor.builder.katalystExceptionHandler
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.response.respond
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

    exception<BoshiDomainException> { call, exception ->
        call.respond(HttpStatusCode.BadRequest, error("DOMAIN_ERROR", exception.message))
    }

    exception<Exception> { call, _ ->
        call.respond(HttpStatusCode.InternalServerError, error("INTERNAL_ERROR", "Internal server error"))
    }
}

private fun error(code: String, message: String?) = buildJsonObject {
    put("code", code)
    put("error", message ?: code)
}
