package com.ead.boshi.app.config

import io.github.darkryh.katalyst.ktor.middleware.katalystMiddleware
import io.ktor.serialization.kotlinx.json.*
import io.ktor.server.application.*
import io.ktor.server.plugins.contentnegotiation.*

fun Application.contentNegotiation() = katalystMiddleware {
    install(ContentNegotiation) {
        json()
    }
}