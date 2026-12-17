package com.ead.playground

import com.ead.boshi.application.DeliveryGate
import com.ead.boshi.dns.config.DnsConfig
import com.ead.boshi.dns.resolver.DnsJavaMxLookupClient
import com.ead.boshi.domain.EmailAddress
import com.ead.boshi.domain.Mailbox
import com.ead.boshi.mail.renderer.DkimSigningIdentity
import com.ead.boshi.mail.renderer.JakartaMailMessageRenderer
import com.ead.boshi.mail.renderer.RenderEmailInput
import com.ead.boshi.smtp.transport.Outbound
import com.ead.boshi.smtp.transport.client.SmtpProtocolClient
import com.ead.boshi.smtp.transport.client.SmtpSendRequest
import com.ead.boshi.smtp.transport.config.SmtpTransportConfig
import com.ead.boshi.smtp.transport.config.TlsMode
import io.github.darkryh.katalyst.di.lifecycle.ReadyHook
import io.github.darkryh.katalyst.di.lifecycle.ShutdownHook
import io.github.darkryh.katalyst.di.lifecycle.StartupHook
import java.net.InetAddress
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

// Allow globally routed unicast only. Also restrict the worker at the network boundary.
fun publicDestination(ip: InetAddress): Boolean {
    val bytes = ip.address.map { it.toInt() and 255 }
    val (a, b, c) = bytes
    if (bytes.size == 16) {
        return a in 32..63 && !(a == 32 && b == 1 && (c < 2 || c == 13 && bytes[3] == 184)) &&
            !(a == 32 && b == 2) && !(a == 63 && b == 255)
    }
    return a in 1..223 && a !in listOf(10,127) &&
        !(a == 100 && b in 64..127) && !(a == 169 && b == 254) &&
        !(a == 172 && b in 16..31) && !(a == 192 && b in listOf(0,88,168)) &&
        !(a == 198 && (b in 18..19 || b == 51 && c == 100)) &&
        !(a == 203 && b == 0 && c == 113)
}

class DemoMail(private val store: DemoStore) : StartupHook, ReadyHook, ShutdownHook {
    override val order = 50
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sender = EmailAddress.parse(if (Outbound.sink) "demo@boshi.test" else required("DEMO_FROM"))
    private val hostname = if (Outbound.sink) "localhost" else required("SMTP_LOCAL_HOSTNAME")
    private val contact = if (Outbound.sink) "abuse@boshi.test" else mailbox(required("DEMO_ABUSE"))
    private val signer = if (Outbound.sink && System.getenv("BOSHI_DKIM_ENABLED") != "true") null else DkimSigningIdentity(
        sender.domain, required("BOSHI_DKIM_SELECTOR"), required("BOSHI_DKIM_PRIVATE_KEY_BASE64")
    )
    private val renderer = JakartaMailMessageRenderer()
    private val smtp = SmtpProtocolClient(SmtpTransportConfig(localHostname = hostname))
    private val dns = DnsJavaMxLookupClient(DnsConfig(servers = System.getenv("DNS_SERVERS") ?: "8.8.8.8,1.1.1.1"))
    private val subject = "Hello from Boshi."
    private val page = System.getenv("DEMO_HOST")?.takeIf(String::isNotBlank)?.let { "https://$it" } ?: "(local preview)"
    private val text = """
        Hi there,

        It worked! This is the test email you asked for on the Boshi demo:
        $page

        What is Boshi?
        Boshi is an email server you run yourself. Apps use it to send
        things like receipts, password resets and welcome messages.
        Boshi delivered this email to you, just like it would for an app.

        What do I do now?
        Nothing. This was a one-time test. You have no account with us and
        you are not on a mailing list.

        Didn't ask for this?
        Someone may have typed your address by mistake. To stop test emails
        or report misuse, write to $contact.

        The Boshi demo
    """.trimIndent().replace("\n", "\r\n")
    @Volatile private var lastSuccess = System.nanoTime()
    fun ready() = DeliveryGate.ready && !Files.exists(Path.of("demo.paused")) &&
        System.nanoTime() - lastSuccess < TimeUnit.MINUTES.toNanos(2)

    private fun render(id: String, recipient: String) = renderer.render(RenderEmailInput(
        envelopeFrom = sender.value, from = Mailbox(sender, "Boshi Demo"),
        to = listOf(Mailbox(EmailAddress.parse(recipient))), subject = subject,
        textBody = text, htmlBody = null, messageId = id, messageIdDomain = hostname,
        dateMillis = System.currentTimeMillis(), dkimIdentity = signer
    )).bytes

    override suspend fun onStartup() {
        store.maintain()
        render("startup", sender.value)
    }

    override suspend fun onReady() {
        scope.launch {
            var ticks = 0
            while (isActive) {
                try {
                    if (ticks++ % 30 == 0) store.maintain()
                    if (DeliveryGate.ready && !Files.exists(Path.of("demo.paused"))) {
                        store.claim()?.let { job ->
                            val result = runCatching { deliver(job) }.getOrDefault(DeliveryOutcome.FAILED)
                            store.finish(job, result)
                        }
                    }
                    lastSuccess = System.nanoTime()
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    System.err.println("Demo queue unavailable")
                }
                delay(2000)
            }
        }
    }

    override suspend fun onShutdown() {
        scope.coroutineContext.job.cancelAndJoin()
    }

    private fun deliver(job: Job): DeliveryOutcome {
        val host = if (Outbound.sink) "127.0.0.1" else {
            val mx = runCatching { dns.lookup(job.recipient.substringAfter('@')) }.getOrElse { return DeliveryOutcome.RETRY }
            if (mx.isEmpty() || mx.any { it.host.isBlank() || it.host == "." }) return DeliveryOutcome.FAILED
            val target = mx[(job.attempt - 1) % mx.size].host
            if (!target.matches(Regex("[A-Za-z0-9.-]+")) || '.' !in target) return DeliveryOutcome.FAILED
            target
        }
        val addresses = runCatching { InetAddress.getAllByName(host) }.getOrElse { return DeliveryOutcome.RETRY }
        if (!Outbound.sink && !addresses.all(::publicDestination)) return DeliveryOutcome.FAILED
        val reply = smtp.send(SmtpSendRequest(
            host, Outbound.port, if (Outbound.sink) TlsMode.None else TlsMode.StartTls,
            "", "", sender.value, job.recipient, subject, "", text, job.id.toString(),
            render(job.id.toString(), job.recipient), addresses.first()
        ))
        return when {
            reply.success -> DeliveryOutcome.ACCEPTED
            reply.reply?.code == 550 -> DeliveryOutcome.BOUNCE
            reply.reply?.code in 400..499 -> DeliveryOutcome.RETRY
            reply.reply == null -> DeliveryOutcome.UNKNOWN
            else -> DeliveryOutcome.FAILED
        }
    }
}
