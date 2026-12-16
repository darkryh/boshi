package com.ead.boshi.smtp.transport

import com.ead.boshi.application.DeliveryGate
import com.ead.boshi.smtp.transport.client.SmtpProtocolClient
import com.ead.boshi.smtp.transport.config.SmtpTransportConfig
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

object Outbound {
    val sink get() = System.getenv("BOSHI_MAIL_MODE") == "sink"
    val port get() = System.getenv("SMTP_DIRECT_PORT")?.toInt() ?: 25

    fun start() {
        val env = System.getenv()
        require(port in 1..65535)
        val hosts = if (sink) {
            require(env["KATALYST_PROFILE"] == "test" && port > 1024)
            listOf("127.0.0.1")
        } else {
            require(env["BOSHI_MAIL_MODE"] in listOf(null, "live"))
            require(env["SMTP_LOCAL_HOSTNAME"]?.matches(Regex("[A-Za-z0-9.-]+")) == true) {
                "Set SMTP_LOCAL_HOSTNAME for live delivery"
            }
            requireNotNull(env["BOSHI_PROBE_HOSTS"]) { "Set BOSHI_PROBE_HOSTS for live delivery" }
                .split(',').map(String::trim).also { require(it.size in 1..2 && it.none(String::isEmpty)) }
        }
        val client = SmtpProtocolClient(SmtpTransportConfig(
            localHostname = env["SMTP_LOCAL_HOSTNAME"] ?: "localhost",
            connectTimeoutSeconds = 3, readTimeoutSeconds = 4
        ))
        fun healthy() = hosts.any { client.probe(it, port, !sink) }
        DeliveryGate.ready = healthy()
        check(DeliveryGate.ready) { "Outbound SMTP preflight failed" }
        val timer = Executors.newSingleThreadScheduledExecutor { Thread(it, "smtp-health").apply { isDaemon = true } }
        var changes = 0
        timer.scheduleWithFixedDelay({
            val ok = runCatching { healthy() }.getOrDefault(false)
            changes = if (ok == DeliveryGate.ready) 0 else changes + 1
            if (changes >= 2) {
                DeliveryGate.ready = ok
                changes = 0
            }
        }, 30, 30, TimeUnit.SECONDS)
    }
}
