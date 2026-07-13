package com.ead.boshi.observability.routes

import com.ead.boshi.observability.ReadinessInspection
import com.ead.boshi.observability.ReadinessService
import io.github.darkryh.katalyst.ktor.builder.katalystRouting
import io.github.darkryh.katalyst.ktor.extension.ktInject
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import kotlinx.serialization.Serializable

@Serializable
data class HealthResponse(
    val status: String,
    val revision: String = System.getenv("BOSHI_RELEASE_SHA") ?: "unknown"
)

@Serializable
data class ProductionReadinessResponse(
    val status: String,
    val failures: List<String>,
    val components: Map<String, String>,
    val revision: String,
    val artifactSha256: String
)

fun Route.healthRoutes() = katalystRouting {
    val readiness by ktInject<ReadinessService>()

    get("/health") {
        call.respond(HealthResponse("UP"))
    }

    get("/ready") {
        call.respondInspection(readiness.inspect(production = false))
    }

    get("/ready/production") {
        call.respondInspection(readiness.inspect(production = true))
    }
}

private suspend fun io.ktor.server.application.ApplicationCall.respondInspection(inspection: ReadinessInspection) {
    val response = ProductionReadinessResponse(
        status = if (inspection.ready) "READY" else "NOT_READY",
        failures = inspection.failures,
        components = inspection.components,
        revision = inspection.releaseRevision,
        artifactSha256 = inspection.artifactSha256
    )
    if (inspection.ready) {
        respond(response)
    } else {
        respond(HttpStatusCode.ServiceUnavailable, response)
    }
}
