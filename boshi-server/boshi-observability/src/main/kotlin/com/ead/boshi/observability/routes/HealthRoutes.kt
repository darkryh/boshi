package com.ead.boshi.observability.routes

import io.github.darkryh.katalyst.config.provider.booleanOrNull
import io.github.darkryh.katalyst.config.provider.stringOrNull
import io.github.darkryh.katalyst.core.config.ConfigProvider
import io.github.darkryh.katalyst.ktor.builder.katalystRouting
import io.github.darkryh.katalyst.ktor.extension.ktInject
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import kotlinx.serialization.Serializable

@Serializable
data class HealthResponse(
    val status: String
)

@Serializable
data class ProductionReadinessResponse(
    val status: String,
    val failures: List<String>
)

fun Route.healthRoutes() = katalystRouting {
    val config by ktInject<ConfigProvider>()

    get("/health") {
        call.respond(HealthResponse("UP"))
    }

    get("/ready") {
        call.respond(HealthResponse("READY"))
    }

    get("/ready/production") {
        val failures = productionReadinessFailures(config)
        if (failures.isEmpty()) {
            call.respond(ProductionReadinessResponse("READY", emptyList()))
        } else {
            call.respond(HttpStatusCode.ServiceUnavailable, ProductionReadinessResponse("NOT_READY", failures))
        }
    }
}

private fun productionReadinessFailures(config: ConfigProvider): List<String> = buildList {
    if ((config.stringOrNull("boshi.auth.apiKey") ?: "12345") == "12345") {
        add("boshi.auth.apiKey must not use the default development value")
    }
    if ((config.stringOrNull("boshi.smtp.localHostname") ?: "mail.boshi.local") == "mail.boshi.local") {
        add("boshi.smtp.localHostname must be a real production hostname")
    }
    val dkimEnabled = config.booleanOrNull("boshi.dkim.enabled") ?: false
    if (dkimEnabled && config.stringOrNull("boshi.dkim.defaultSelector").isNullOrBlank()) {
        add("boshi.dkim.defaultSelector is required when DKIM is enabled")
    }
    if (dkimEnabled && config.stringOrNull("boshi.dkim.domain").isNullOrBlank()) {
        add("boshi.dkim.domain is required when DKIM is enabled")
    }
    if (dkimEnabled && config.stringOrNull("boshi.dkim.privateKeyBase64").isNullOrBlank()) {
        add("boshi.dkim.privateKeyBase64 is required when DKIM is enabled")
    }
}
