package com.ead.boshi.observability.routes

import io.github.darkryh.katalyst.ktor.builder.katalystRouting
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import kotlinx.serialization.Serializable

@Serializable
data class HealthResponse(
    val status: String
)

fun Route.healthRoutes() = katalystRouting {
    get("/health") {
        call.respond(HealthResponse("UP"))
    }

    get("/ready") {
        call.respond(HealthResponse("READY"))
    }
}
