package com.ead.playground

import com.ead.boshi.domain.EmailAddress
import com.ead.boshi.dns.config.DnsConfig
import com.ead.boshi.dns.resolver.DnsJavaMxLookupClient
import com.ead.boshi.smtp.transport.Outbound
import io.github.darkryh.katalyst.config.yaml.enableYamlConfiguration
import io.github.darkryh.katalyst.di.feature.enableServerTuning
import io.github.darkryh.katalyst.di.katalystApplication
import io.github.darkryh.katalyst.koin.KoinBeanEngine
import io.github.darkryh.katalyst.ktor.builder.katalystRouting
import io.github.darkryh.katalyst.ktor.engine.netty.NettyServer
import io.github.darkryh.katalyst.ktor.extension.ktInject
import io.github.darkryh.katalyst.migrations.extensions.enableMigrations
import io.ktor.http.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.utils.io.*
import java.net.InetAddress
import java.net.URI
import java.net.URLEncoder
import java.time.Instant
import java.util.UUID
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.io.readString
import kotlinx.serialization.json.*

internal fun required(name: String) = requireNotNull(System.getenv(name)?.takeIf(String::isNotBlank)) { "Set $name" }

fun main(args: Array<String>) {
    if (args.contentEquals(arrayOf("--check-mx"))) {
        val lookup = DnsJavaMxLookupClient(DnsConfig(servers = required("DNS_SERVERS")))
        lookup.lookup(required("BOSHI_MX_DOMAIN")).forEach { println("${it.priority} ${it.host}") }
        return
    }
    Outbound.start()
    if (!Outbound.sink) {
        required("DEMO_CHALLENGE_SECRET")
        required("DEMO_HOST")
        require(URI(required("DEMO_DB_URL").removePrefix("jdbc:")).path == "/boshi_demo")
        require(required("DEMO_DB_USER") == "boshi_demo")
        require(Outbound.port == 25)
        require(!System.getenv("DEMO_ALLOWLIST").isNullOrBlank() || System.getenv("DEMO_PUBLIC") == "true") {
            "Configure pilot recipients or explicitly open public sending"
        }
    }
    require(required("DEMO_DB_URL").startsWith("jdbc:postgresql://"))
    required("DEMO_DB_USER")
    required("DEMO_DB_PASSWORD")
    require(required("DEMO_QUOTA_SECRET").length >= 32)
    katalystApplication(args) {
        engine(NettyServer)
        beanEngine(KoinBeanEngine)
        features {
            enableYamlConfiguration()
            enableServerTuning()
            enableMigrations()
        }
        database { fromConfiguration() }
        schema { none() }
        scanPackages("com.ead.playground")
    }
}

fun network(raw: String): String {
    require('%' !in raw)
    val address = InetAddress.ofLiteral(raw).address
    if (address.size == 16) address.fill(0, 8)
    return InetAddress.getByAddress(address).hostAddress
}

fun mailbox(raw: String): String {
    require(raw.length in 3..254 && raw.all { it.code in 33..126 })
    val local = raw.substringBefore('@')
    require(local.length <= 64 && !local.startsWith('.') && !local.endsWith('.') && ".." !in local)
    require('.' in raw.substringAfter('@'))
    return runCatching { EmailAddress.parse(raw).value }.getOrNull() ?: throw IllegalArgumentException()
}

private fun pilotAllows(recipient: String): Boolean {
    val allowed = System.getenv("DEMO_ALLOWLIST")
    return allowed.isNullOrBlank() || allowed.split(',').any { it.trim().equals(recipient, ignoreCase = true) }
}

private fun verified(proof: String): Boolean {
    if (Outbound.sink) return true
    require(proof.length in 1..2048)
    val connection = URI("https://challenges.cloudflare.com/turnstile/v0/siteverify")
        .toURL().openConnection() as HttpsURLConnection
    try {
        connection.connectTimeout = 3000
        connection.readTimeout = 4000
        connection.instanceFollowRedirects = false
        connection.doOutput = true
        val body = mapOf("secret" to required("DEMO_CHALLENGE_SECRET"), "response" to proof)
            .entries.joinToString("&") { it.key + "=" + URLEncoder.encode(it.value, Charsets.UTF_8) }
        connection.outputStream.use { it.write(body.toByteArray()) }
        val result = Json.parseToJsonElement(connection.inputStream.bufferedReader().use { it.readText() }).jsonObject
        return result["success"] == JsonPrimitive(true) && result["hostname"] == JsonPrimitive(required("DEMO_HOST")) &&
            result["action"] == JsonPrimitive("send")
    } finally {
        connection.disconnect()
    }
}

fun Route.demoRoutes() = katalystRouting {
    val store by ktInject<DemoStore>()
    val mail by ktInject<DemoMail>()
    get("/ready") {
        val ok = mail.ready()
        System.getenv("BOSHI_RELEASE_SHA")?.let { call.response.headers.append("X-Boshi-Revision", it) }
        call.respondText(if (ok) "READY" else "UNAVAILABLE",
            status = if (ok) HttpStatusCode.OK else HttpStatusCode.ServiceUnavailable)
    }
    post("/v1/demo/send") {
        val request = call.request
        if (!mail.ready()) return@post call.respondText("Unavailable", status = HttpStatusCode.ServiceUnavailable)
        if (request.local.remoteAddress !in setOf("127.0.0.1", "::1")) {
            return@post call.respondText("Forbidden", status = HttpStatusCode.Forbidden)
        }
        try {
            require(request.contentType().withoutParameters() == ContentType.Application.Json)
            require((request.contentLength() ?: 0) in 1L..4096L)
            val source = network(requireNotNull(request.headers.getAll("X-Real-IP")?.singleOrNull()))
            val key = UUID.fromString(requireNotNull(request.headers["Idempotency-Key"]))
            val body = call.receiveChannel().readBuffer(4097L)
            require(body.size == request.contentLength())
            val data = Json.parseToJsonElement(body.readString()) as? JsonObject ?: throw IllegalArgumentException()
            require(data.keys == setOf("recipient", "proof") && data.values.all { it is JsonPrimitive && it.isString })
            val recipient = mailbox(data.getValue("recipient").jsonPrimitive.content)
            if (!pilotAllows(recipient)) return@post call.respondText("Forbidden", status = HttpStatusCode.Forbidden)
            val verified = withContext(Dispatchers.IO) { verified(data.getValue("proof").jsonPrimitive.content) }
            if (!verified) return@post call.respondText("Forbidden", status = HttpStatusCode.Forbidden)
            if (!mail.ready()) return@post call.respondText("Unavailable", status = HttpStatusCode.ServiceUnavailable)
            val receipt = store.enqueue(source, recipient, key)
            call.respondText(buildJsonObject {
                put("receipt", receipt.id.toString())
                put("remaining", receipt.remaining)
                put("resetAt", receipt.reset)
            }.toString(), ContentType.Application.Json, HttpStatusCode.Accepted)
        } catch (limit: Quota) {
            call.response.headers.append("Retry-After", (limit.reset - Instant.now().epochSecond).coerceAtLeast(1).toString())
            call.respondText("Daily limit reached", status = HttpStatusCode.TooManyRequests)
        } catch (_: Conflict) {
            call.respondText("Conflict", status = HttpStatusCode.Conflict)
        } catch (_: Suppressed) {
            call.respondText("Unavailable", status = HttpStatusCode.Forbidden)
        } catch (cancel: kotlinx.coroutines.CancellationException) {
            throw cancel
        } catch (_: IllegalArgumentException) {
            call.respondText("Invalid request", status = HttpStatusCode.BadRequest)
        } catch (_: Exception) {
            call.respondText("Unavailable", status = HttpStatusCode.ServiceUnavailable)
        }
    }
}
