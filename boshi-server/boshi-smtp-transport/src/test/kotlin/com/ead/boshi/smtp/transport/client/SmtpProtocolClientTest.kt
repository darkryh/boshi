package com.ead.boshi.smtp.transport.client

import com.ead.boshi.domain.DeliveryFailureKind
import com.ead.boshi.smtp.transport.config.SmtpTransportConfig
import com.ead.boshi.smtp.transport.config.TlsMode
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.ServerSocket
import kotlin.concurrent.thread

class SmtpProtocolClientTest {
    @Test
    fun `probe quits after EHLO without an envelope`() {
        FakeSmtpServer(listOf("EHLO" to "250 hello\r\n", "QUIT" to "221 bye\r\n")).use {
            assertTrue(client().probe("127.0.0.1", it.port, false))
        }
    }

    @Test
    fun `probe fails if required TLS is unavailable`() {
        FakeSmtpServer(listOf("EHLO" to "250 hello\r\n", "STARTTLS" to "454 unavailable\r\n")).use {
            assertFalse(client().probe("127.0.0.1", it.port, true))
        }
    }

    @Test
    fun `probe rejects an oversized response`() {
        FakeSmtpServer(listOf("EHLO" to ("250 " + "x".repeat(2048) + "\r\n"))).use {
            assertFalse(client().probe("127.0.0.1", it.port, false))
        }
    }

    @Test
    fun `valid smtp conversation succeeds`() {
        FakeSmtpServer(
            script = listOf(
                "EHLO" to "250-mx.local\r\n250 STARTTLS\r\n",
                "MAIL FROM" to "250 OK\r\n",
                "RCPT TO" to "250 OK\r\n",
                "DATA" to "354 End data\r\n",
                "." to "250 queued\r\n",
                "QUIT" to "221 bye\r\n"
            )
        ).use { server ->
            val result = client().send(request(server.port))

            assertTrue(result.success)
            assertEquals(250, result.reply?.code)
        }
    }

    @Test
    fun `rejected recipient is classified from smtp code`() {
        FakeSmtpServer(
            script = listOf(
                "EHLO" to "250 OK\r\n",
                "MAIL FROM" to "250 OK\r\n",
                "RCPT TO" to "550 no user\r\n"
            )
        ).use { server ->
            val result = client().send(request(server.port))

            assertFalse(result.success)
            assertEquals(DeliveryFailureKind.PermanentSmtpFailure, result.failureKind)
            assertEquals(550, result.reply?.code)
        }
    }

    @Test
    fun `temporary server failure is classified as temporary`() {
        FakeSmtpServer(
            script = listOf(
                "EHLO" to "421 try later\r\n"
            )
        ).use { server ->
            val result = client().send(request(server.port))

            assertFalse(result.success)
            assertEquals(DeliveryFailureKind.TemporarySmtpFailure, result.failureKind)
        }
    }

    @Test
    fun `smtp data dot stuffs body lines that start with dot`() {
        CapturingDataSmtpServer().use { server ->
            val result = client().send(
                request(server.port).copy(
                    mimeData = "Subject: Dot\r\n\r\n.first\r\n.\r\nlast".toByteArray()
                )
            )

            assertTrue(result.success)
            assertTrue(server.dataLines.contains("..first"))
            assertTrue(server.dataLines.contains(".."))
            assertFalse(server.dataLines.contains(".first"))
        }
    }

    private fun client() = SmtpProtocolClient(SmtpTransportConfig(connectTimeoutSeconds = 2, readTimeoutSeconds = 2))

    private fun request(port: Int) = SmtpSendRequest(
        host = "127.0.0.1",
        port = port,
        tlsMode = TlsMode.None,
        username = "",
        password = "",
        sender = "sender@example.com",
        recipient = "recipient@example.com",
        subject = "Subject",
        htmlBody = "<p>Hello</p>",
        textBody = null,
        messageId = "msg-1"
    )
}

private class CapturingDataSmtpServer : AutoCloseable {
    private val socket = ServerSocket(0)
    val port: Int = socket.localPort
    val dataLines = mutableListOf<String>()
    private val worker = thread(start = true) {
        socket.accept().use { client ->
            val reader = BufferedReader(InputStreamReader(client.getInputStream()))
            val writer = BufferedWriter(OutputStreamWriter(client.getOutputStream()))
            writer.write("220 fake smtp\r\n")
            writer.flush()

            while (true) {
                val line = reader.readLine() ?: break
                when {
                    line.startsWith("EHLO") -> writer.reply("250 OK")
                    line.startsWith("MAIL FROM") -> writer.reply("250 OK")
                    line.startsWith("RCPT TO") -> writer.reply("250 OK")
                    line == "DATA" -> {
                        writer.reply("354 End data")
                        while (true) {
                            val data = reader.readLine() ?: break
                            if (data == ".") break
                            dataLines += data
                        }
                        writer.reply("250 queued")
                    }
                    line == "QUIT" -> {
                        writer.reply("221 bye")
                        break
                    }
                }
            }
        }
    }

    private fun BufferedWriter.reply(line: String) {
        write("$line\r\n")
        flush()
    }

    override fun close() {
        socket.close()
        worker.join(1_000)
    }
}

private class FakeSmtpServer(
    private val script: List<Pair<String, String>>
) : AutoCloseable {
    private val socket = ServerSocket(0)
    val port: Int = socket.localPort
    private val worker = thread(start = true) {
        socket.accept().use { client ->
            val reader = BufferedReader(InputStreamReader(client.getInputStream()))
            val writer = BufferedWriter(OutputStreamWriter(client.getOutputStream()))
            writer.write("220 fake smtp\r\n")
            writer.flush()

            var dataMode = false
            for ((expectedPrefix, response) in script) {
                val line = if (dataMode) {
                    var current: String
                    do {
                        current = reader.readLine()
                    } while (current != ".")
                    dataMode = false
                    "."
                } else {
                    reader.readLine()
                }
                check(line.startsWith(expectedPrefix)) { "Expected $expectedPrefix but received $line" }
                writer.write(response)
                writer.flush()
                if (line == "DATA") dataMode = true
            }
        }
    }

    override fun close() {
        socket.close()
        worker.join(1_000)
    }
}
