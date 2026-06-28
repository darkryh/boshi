package com.ead.boshi.auth

import io.github.darkryh.katalyst.ktor.builder.katalystRouting
import io.github.darkryh.katalyst.testing.core.inMemoryDatabaseConfig
import io.github.darkryh.katalyst.testing.ktor.katalystTestApplication
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.auth.authenticate
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

@Suppress("unused")
fun Route.testRoutes() = katalystRouting {
    authenticate("api-key") {
        get("/test-protected") {
            call.respondText("authenticated")
        }
    }
}

class AuthenticationMiddlewareTest {

    @Test
    fun `request with correct token succeeds`() = katalystTestApplication(
        configureEnvironment = {
            database(inMemoryDatabaseConfig())
            scan("com.ead.boshi.auth")
            config("authentication.api-key", "test-api-key")
        }
    ) { env ->
        val response = client.get("/test-protected") {
            bearerAuth("test-api-key")
        }
        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals("authenticated", response.bodyAsText())
    }

    @Test
    fun `request with incorrect token is rejected`() = katalystTestApplication(
        configureEnvironment = {
            database(inMemoryDatabaseConfig())
            scan("com.ead.boshi.auth")
            config("authentication.api-key", "test-api-key")
        }
    ) { env ->
        val response = client.get("/test-protected") {
            bearerAuth("wrong-key")
        }
        assertEquals(HttpStatusCode.Unauthorized, response.status)
    }

    @Test
    fun `request with missing token is rejected`() = katalystTestApplication(
        configureEnvironment = {
            database(inMemoryDatabaseConfig())
            scan("com.ead.boshi.auth")
            config("authentication.api-key", "test-api-key")
        }
    ) { env ->
        val response = client.get("/test-protected")
        assertEquals(HttpStatusCode.Unauthorized, response.status)
    }
}
