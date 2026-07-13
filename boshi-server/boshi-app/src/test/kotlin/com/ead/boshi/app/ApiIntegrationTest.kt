package com.ead.boshi.app

import com.ead.boshi.api.dto.EmailStatsResponse
import com.ead.boshi.api.dto.EmailStatusResponse
import com.ead.boshi.api.dto.CreatedProjectApiKeyResponse
import com.ead.boshi.api.dto.ProjectResponse
import com.ead.boshi.api.dto.SubmitEmailResponse
import io.github.darkryh.katalyst.config.DatabaseConfig
import io.github.darkryh.katalyst.testing.ktor.katalystTestApplication
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ApiIntegrationTest {
    @Test
    fun `email API flow is authenticated and route order is stable`() = katalystTestApplication(
        configureEnvironment = {
            database(testDbConfig())
            scan("com.ead.boshi")
            config(mapOf(
                "boshi.auth.apiKey" to "test-api-key",
                "authentication.api-key" to "test-api-key",
                "boshi.admin.apiKey" to "admin-test-key",
                "boshi.bootstrap.apiKey" to "test-api-key",
                "boshi.smtp.direct.port" to 25,
                "boshi.smtp.server.port" to 0,  // ephemeral: tests must not bind the real SMTP port
                "boshi.delivery.maxAttempts" to 3
            ))
        }
    ) {
        val unauthorized = client.get("/emails/stats")
        assertEquals(HttpStatusCode.Unauthorized, unauthorized.status)

        val send = client.post("/emails") {
            bearerAuth("test-api-key")
            header(HttpHeaders.ContentType, ContentType.Application.Json.toString())
            setBody(
                """
                {
                  "from": {"email": "sender@example.com", "name": "Sender"},
                  "to": [{"email": "recipient@example.com", "name": "Recipient"}],
                  "content": {
                    "subject": "Hello",
                    "html": "<p>Hello</p>"
                  },
                  "metadata": {"source": "test"}
                }
                """.trimIndent()
            )
        }
        assertEquals(HttpStatusCode.Accepted, send.status)
        val sendBody = Json.decodeFromString<SubmitEmailResponse>(send.bodyAsText())
        assertNotNull(sendBody.messageId)
        assertEquals("Queued", sendBody.status)

        val stats = client.get("/emails/stats") {
            bearerAuth("test-api-key")
        }
        assertEquals(HttpStatusCode.OK, stats.status)
        val statsBody = Json.decodeFromString<EmailStatsResponse>(stats.bodyAsText())
        assertEquals(1, statsBody.totalMessages)
        assertEquals(1, statsBody.queuedRecipients)

        val status = client.get("/emails/${sendBody.messageId}") {
            bearerAuth("test-api-key")
        }
        assertEquals(HttpStatusCode.OK, status.status)
        val statusBody = Json.decodeFromString<EmailStatusResponse>(status.bodyAsText())
        assertEquals(sendBody.messageId, statusBody.messageId)
        assertEquals("Queued", statusBody.status)

        val missing = client.get("/emails/missing") {
            bearerAuth("test-api-key")
        }
        assertEquals(HttpStatusCode.NotFound, missing.status)
        assertTrue(missing.bodyAsText().contains("MESSAGE_NOT_FOUND"))
    }

    @Test
    fun `admin can create project api key and project can send email`() = katalystTestApplication(
        configureEnvironment = {
            database(testDbConfig())
            scan("com.ead.boshi")
            config(mapOf(
                "boshi.auth.apiKey" to "test-api-key",
                "authentication.api-key" to "test-api-key",
                "boshi.admin.apiKey" to "admin-test-key",
                "boshi.bootstrap.apiKey" to "test-api-key",
                "boshi.smtp.server.port" to 0
            ))
        }
    ) {
        val projectResponse = client.post("/projects") {
            bearerAuth("admin-test-key")
            header(HttpHeaders.ContentType, ContentType.Application.Json.toString())
            setBody(
                """
                {
                  "projectKey": "billing-app",
                  "name": "Billing App"
                }
                """.trimIndent()
            )
        }
        assertEquals(HttpStatusCode.Created, projectResponse.status)
        val project = Json.decodeFromString<ProjectResponse>(projectResponse.bodyAsText())

        val keyResponse = client.post("/projects/${project.projectId}/api-keys") {
            bearerAuth("admin-test-key")
            header(HttpHeaders.ContentType, ContentType.Application.Json.toString())
            setBody("""{"name":"billing-backend"}""")
        }
        assertEquals(HttpStatusCode.Created, keyResponse.status)
        val apiKey = Json.decodeFromString<CreatedProjectApiKeyResponse>(keyResponse.bodyAsText())
        assertTrue(apiKey.key.startsWith("boshi_live_"))

        val sender = client.post("/sender-identities") {
            bearerAuth(apiKey.key)
            header(HttpHeaders.ContentType, ContentType.Application.Json.toString())
            setBody("""{"domain":"billing.example.com"}""")
        }
        assertEquals(HttpStatusCode.Created, sender.status)
        assertTrue(sender.bodyAsText().contains("\"status\":\"Pending\""))

        val activateSender = client.post("/projects/${project.projectId}/sender-identities/activate") {
            bearerAuth("admin-test-key")
            header(HttpHeaders.ContentType, ContentType.Application.Json.toString())
            setBody("""{"domain":"billing.example.com"}""")
        }
        assertEquals(HttpStatusCode.OK, activateSender.status)

        val send = client.post("/emails") {
            bearerAuth(apiKey.key)
            header(HttpHeaders.ContentType, ContentType.Application.Json.toString())
            setBody(
                """
                {
                  "from": {"email": "no-reply@billing.example.com", "name": "Billing"},
                  "to": [{"email": "recipient@example.com"}],
                  "content": {
                    "subject": "Invoice ready",
                    "html": "<p>Invoice ready</p>"
                  }
                }
                """.trimIndent()
            )
        }
        assertEquals(HttpStatusCode.Accepted, send.status)
    }

    @Test
    fun `health endpoints are stable json`() = katalystTestApplication(
        configureEnvironment = {
            database(testDbConfig())
            scan("com.ead.boshi")
            config("boshi.auth.apiKey", "test-api-key")
            config("authentication.api-key", "test-api-key")
            config("boshi.admin.apiKey", "admin-test-key")
            config("boshi.bootstrap.apiKey", "test-api-key")
            config("boshi.smtp.server.port", 0)  // ephemeral: tests must not bind the real SMTP port
        }
    ) {
        val health = client.get("/health")
        assertEquals(HttpStatusCode.OK, health.status)
        assertTrue(health.bodyAsText().contains("UP"))

        val ready = client.get("/ready")
        assertEquals(HttpStatusCode.OK, ready.status)
        assertTrue(ready.bodyAsText().contains("READY"))
        assertTrue(ready.bodyAsText().contains("database"))
        assertTrue(ready.bodyAsText().contains("scheduler"))
        assertTrue(ready.bodyAsText().contains("smtp"))

        val production = client.get("/ready/production")
        assertEquals(HttpStatusCode.ServiceUnavailable, production.status)
        assertTrue(production.bodyAsText().contains("configuration"))
    }

    private fun testDbConfig() = DatabaseConfig(
        url = "jdbc:h2:mem:api_${System.nanoTime()};DB_CLOSE_DELAY=-1;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE",
        driver = "org.h2.Driver",
        username = "sa",
        password = ""
    )
}
