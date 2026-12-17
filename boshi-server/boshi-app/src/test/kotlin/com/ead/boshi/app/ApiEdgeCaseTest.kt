package com.ead.boshi.app

import com.ead.boshi.api.dto.EmailStatsResponse
import com.ead.boshi.api.dto.SubmitEmailResponse
import io.github.darkryh.katalyst.config.DatabaseConfig
import io.github.darkryh.katalyst.testing.ktor.katalystTestApplication
import io.ktor.client.HttpClient
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Requests that clients get wrong in practice must get clear 4xx answers, never a 500. */
class ApiEdgeCaseTest {
    private val apiKey = "test-api-key"

    @Test
    fun `repeating a send with the same idempotency key returns the first receipt`() = boshi {
        val body = email(subject = "Invoice 1042", idempotencyKey = "invoice-1042")

        val first = send(body)
        assertEquals(HttpStatusCode.Accepted, first.status, first.bodyAsText())
        val firstReceipt = Json.decodeFromString<SubmitEmailResponse>(first.bodyAsText())

        val retry = send(body)
        assertEquals(HttpStatusCode.Accepted, retry.status, retry.bodyAsText())
        val retryReceipt = Json.decodeFromString<SubmitEmailResponse>(retry.bodyAsText())

        assertEquals(firstReceipt.messageId, retryReceipt.messageId)
        assertEquals(firstReceipt.recipients, retryReceipt.recipients)
        assertEquals(1, stats().totalMessages, "a retry must not queue a second email")
        assertEquals(2, stats().queuedRecipients, "each recipient is queued once")
    }

    @Test
    fun `reusing an idempotency key for a different email is a conflict`() = boshi {
        assertEquals(HttpStatusCode.Accepted, send(email(subject = "Invoice 1042", idempotencyKey = "k-1")).status)

        val other = send(email(subject = "Something else", idempotencyKey = "k-1"))
        assertEquals(HttpStatusCode.Conflict, other.status, other.bodyAsText())
        assertTrue(other.bodyAsText().contains("IDEMPOTENCY_KEY_REUSED"), other.bodyAsText())
        assertEquals(1, stats().totalMessages)
    }

    @Test
    fun `malformed json is a bad request`() = boshi {
        val response = send("{")
        assertEquals(HttpStatusCode.BadRequest, response.status, response.bodyAsText())
        assertTrue(response.bodyAsText().contains("INVALID_REQUEST"), response.bodyAsText())
    }

    @Test
    fun `a body missing required fields or with wrong types is a bad request`() = boshi {
        val noFrom = send("""{"to":[{"email":"a@example.org"}],"content":{"subject":"x","text":"y"}}""")
        assertEquals(HttpStatusCode.BadRequest, noFrom.status, noFrom.bodyAsText())
        assertTrue(noFrom.bodyAsText().contains("INVALID_REQUEST"), noFrom.bodyAsText())

        val wrongType = send("""{"from":{"email":"sender@example.com"},"to":"a@example.org","content":{"subject":"x"}}""")
        assertEquals(HttpStatusCode.BadRequest, wrongType.status, wrongType.bodyAsText())
    }

    @Test
    fun `malformed json on admin routes is a bad request`() = boshi {
        val response = client.post("/projects") {
            bearerAuth("admin-test-key")
            header(HttpHeaders.ContentType, ContentType.Application.Json.toString())
            setBody("{not json")
        }
        assertEquals(HttpStatusCode.BadRequest, response.status, response.bodyAsText())
    }

    @Test
    fun `a template sent without variables is rejected instead of sent with raw placeholders`() = boshi {
        createTemplate("""{"key":"welcome","name":"Welcome","subject":"Welcome {{ name }}","text":"Hi {{name}}"}""")

        val noVariables = send(templateEmail("""{"key":"welcome"}"""))
        assertEquals(HttpStatusCode.BadRequest, noVariables.status, noVariables.bodyAsText())
        assertTrue(noVariables.bodyAsText().contains("Missing template variable 'name'"), noVariables.bodyAsText())

        val emptyVariables = send(templateEmail("""{"key":"welcome","variables":{}}"""))
        assertEquals(HttpStatusCode.BadRequest, emptyVariables.status, emptyVariables.bodyAsText())

        assertEquals(0, stats().totalMessages)
    }

    @Test
    fun `a template without placeholders still sends without variables`() = boshi {
        createTemplate("""{"key":"notice","name":"Notice","subject":"Service notice","text":"All systems normal."}""")
        val response = send(templateEmail("""{"key":"notice"}"""))
        assertEquals(HttpStatusCode.Accepted, response.status, response.bodyAsText())
    }

    private fun boshi(block: suspend Scope.() -> Unit) = katalystTestApplication(
        configureEnvironment = {
            database(
                DatabaseConfig(
                    url = "jdbc:h2:mem:edge_${System.nanoTime()};DB_CLOSE_DELAY=-1;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE",
                    driver = "org.h2.Driver",
                    username = "sa",
                    password = ""
                )
            )
            scan("com.ead.boshi")
            config(mapOf(
                "boshi.auth.apiKey" to apiKey,
                "authentication.api-key" to apiKey,
                "boshi.admin.apiKey" to "admin-test-key",
                "boshi.bootstrap.apiKey" to apiKey,
                "boshi.smtp.server.port" to 0
            ))
        }
    ) {
        Scope(client).block()
    }

    private inner class Scope(val client: HttpClient) {
        suspend fun send(body: String): HttpResponse = client.post("/emails") {
            bearerAuth(apiKey)
            header(HttpHeaders.ContentType, ContentType.Application.Json.toString())
            setBody(body)
        }

        suspend fun createTemplate(body: String) {
            val response = client.post("/templates") {
                bearerAuth(apiKey)
                header(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                setBody(body)
            }
            assertEquals(HttpStatusCode.Created, response.status, response.bodyAsText())
        }

        suspend fun stats(): EmailStatsResponse =
            Json.decodeFromString(client.get("/emails/stats") { bearerAuth(apiKey) }.bodyAsText())
    }

    private fun email(subject: String, idempotencyKey: String) = """
        {
          "from": {"email": "billing@example.com"},
          "to": [{"email": "ana@example.org"}, {"email": "bo@example.org"}],
          "content": {"subject": "$subject", "text": "Your invoice is ready."},
          "idempotencyKey": "$idempotencyKey"
        }
    """.trimIndent()

    private fun templateEmail(template: String) = """
        {"from": {"email": "hello@example.com"}, "to": [{"email": "ana@example.org"}], "template": $template}
    """.trimIndent()
}
