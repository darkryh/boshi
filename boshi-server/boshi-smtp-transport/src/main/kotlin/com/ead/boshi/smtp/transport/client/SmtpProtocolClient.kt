package com.ead.boshi.smtp.transport.client

import com.ead.boshi.domain.DeliveryFailureKind
import com.ead.boshi.domain.SmtpReply
import com.ead.boshi.smtp.transport.config.SmtpTransportConfig
import com.ead.boshi.smtp.transport.config.TlsMode
import io.github.darkryh.katalyst.core.component.Component
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.Locale
import javax.net.ssl.SSLSocketFactory

data class SmtpSendRequest(
    val host: String,
    val port: Int,
    val tlsMode: TlsMode,
    val username: String,
    val password: String,
    val sender: String,
    val recipient: String,
    val subject: String,
    val htmlBody: String,
    val textBody: String?,
    val messageId: String,
    val mimeData: ByteArray? = null,
    val address: java.net.InetAddress? = null
)

data class SmtpSendResult(
    val success: Boolean,
    val reply: SmtpReply?,
    val failureKind: DeliveryFailureKind?,
    val errorMessage: String?
)

class SmtpProtocolClient(
    private val config: SmtpTransportConfig
) : Component {
    fun send(request: SmtpSendRequest): SmtpSendResult =
        exchange(request.host, request.port, request.tlsMode, request)

    // A probe cannot submit a message. It stops after negotiating the session.
    fun probe(host: String, port: Int, tls: Boolean): Boolean =
        exchange(host, port, if (tls) TlsMode.StartTls else TlsMode.None, null).success

    private fun exchange(host: String, port: Int, mode: TlsMode, request: SmtpSendRequest?): SmtpSendResult {
        val socket = Socket()
        // A socket read timeout alone cannot stop a peer that trickles partial replies.
        val deadline = Thread.startVirtualThread {
            try {
                Thread.sleep(if (request == null) 10_000L else 60_000L)
                socket.close()
            } catch (_: InterruptedException) {
                // Normal completion cancels the deadline.
            }
        }
        return try {
            socket.soTimeout = config.readTimeoutSeconds * 1000
            val endpoint = request?.address?.let { InetSocketAddress(it, port) }
                ?: InetSocketAddress(host, port)
            socket.connect(endpoint, config.connectTimeoutSeconds * 1000)

            fun secureSocket(): Socket {
                val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
                val tls = factory.createSocket(socket, host, port, true) as javax.net.ssl.SSLSocket
                tls.sslParameters = tls.sslParameters.apply { endpointIdentificationAlgorithm = "HTTPS" }
                tls.startHandshake()
                return tls
            }

            var activeSocket = if (mode == TlsMode.Implicit) secureSocket() else socket
            var reader = BufferedReader(InputStreamReader(activeSocket.inputStream))
            var writer = BufferedWriter(OutputStreamWriter(activeSocket.outputStream))

            val welcome = readReply(reader)
            if (welcome.code != 220) return failure(welcome)

            var ehlo = sendCommand(reader, writer, "EHLO ${config.localHostname}")
            if (ehlo.code !in 200..299) return failure(ehlo)

            if (mode == TlsMode.StartTls) {
                val startTls = sendCommand(reader, writer, "STARTTLS")
                if (startTls.code != 220) return failure(startTls)

                activeSocket = secureSocket()
                reader = BufferedReader(InputStreamReader(activeSocket.inputStream))
                writer = BufferedWriter(OutputStreamWriter(activeSocket.outputStream))
                ehlo = sendCommand(reader, writer, "EHLO ${config.localHostname}")
                if (ehlo.code !in 200..299) return failure(ehlo)
            }

            if (request == null) {
                sendCommand(reader, writer, "QUIT")
                return SmtpSendResult(true, ehlo, null, null)
            }

            if (request.username.isNotBlank() && request.password.isNotBlank()) {
                val auth = authenticate(reader, writer, request.username, request.password)
                if (!auth.success) return auth
            }

            sendCommand(reader, writer, "MAIL FROM:<${request.sender}>").also {
                if (it.code !in 200..299) return failure(it)
            }
            sendCommand(reader, writer, "RCPT TO:<${request.recipient}>").also {
                if (it.code !in 200..299) return failure(it)
            }
            sendCommand(reader, writer, "DATA").also {
                if (it.code != 354) return failure(it)
            }

            writeMessage(writer, request)
            val accepted = sendCommand(reader, writer, ".")
            if (accepted.code !in 200..299) return failure(accepted)

            // DATA has been accepted. A disconnect during QUIT must never trigger a retry.
            try {
                sendCommand(reader, writer, "QUIT")
            } catch (_: Exception) {
                // Delivery is already complete.
            }
            SmtpSendResult(success = true, reply = accepted, failureKind = null, errorMessage = null)
        } catch (error: SocketTimeoutException) {
            SmtpSendResult(false, null, DeliveryFailureKind.Timeout, error.message)
        } catch (error: Exception) {
            SmtpSendResult(false, null, DeliveryFailureKind.ConnectionFailure, error.message)
        } finally {
            deadline.interrupt()
            try {
                socket.close()
            } catch (_: java.io.IOException) {
                // Preserve the original delivery outcome.
            }
        }
    }

    private fun authenticate(
        reader: BufferedReader,
        writer: BufferedWriter,
        username: String,
        password: String
    ): SmtpSendResult {
        sendCommand(reader, writer, "AUTH LOGIN").also {
            if (it.code != 334) return failure(it, DeliveryFailureKind.AuthenticationFailure)
        }
        sendCommand(reader, writer, Base64.getEncoder().encodeToString(username.toByteArray())).also {
            if (it.code != 334) return failure(it, DeliveryFailureKind.AuthenticationFailure)
        }
        sendCommand(reader, writer, Base64.getEncoder().encodeToString(password.toByteArray())).also {
            if (it.code != 235) return failure(it, DeliveryFailureKind.AuthenticationFailure)
        }
        return SmtpSendResult(true, null, null, null)
    }

    private fun sendCommand(reader: BufferedReader, writer: BufferedWriter, command: String): SmtpReply {
        writer.write(command)
        writer.write(CRLF)
        writer.flush()
        return readReply(reader)
    }

    private fun readReply(reader: BufferedReader): SmtpReply {
        val lines = mutableListOf<String>()
        while (true) {
            check(lines.size < 100) { "Too many SMTP reply lines" }
            val line = buildString {
                while (true) {
                    val ch = reader.read()
                    check(ch >= 0 && length < 2048) { "Invalid SMTP reply" }
                    if (ch == 10) break
                    if (ch != 13) append(ch.toChar())
                }
            }
            lines += line
            if (line.length < 4 || line[3] != '-') break
        }
        return SmtpReply.parse(lines.joinToString("\n"))
    }

    private fun writeMessage(writer: BufferedWriter, request: SmtpSendRequest) {
        request.mimeData?.let {
            writeDotStuffed(writer, String(it, StandardCharsets.UTF_8))
            writer.flush()
            return
        }

        writer.write("From: <${request.sender}>$CRLF")
        writer.write("To: <${request.recipient}>$CRLF")
        writer.write("Subject: ${request.subject}$CRLF")
        writer.write("Message-ID: <${request.messageId}>$CRLF")
        writer.write("Date: ${RFC_5322_DATE.format(OffsetDateTime.now(ZoneOffset.UTC))}$CRLF")
        writer.write("MIME-Version: 1.0$CRLF")
        writer.write("Content-Type: text/html; charset=UTF-8$CRLF")
        writer.write("Content-Transfer-Encoding: 8bit$CRLF")
        writer.write(CRLF)
        writeDotStuffed(writer, request.htmlBody.ifBlank { request.textBody.orEmpty() })
        writer.flush()
    }

    private fun writeDotStuffed(writer: BufferedWriter, raw: String) {
        val normalized = raw.replace("\r\n", "\n").replace('\r', '\n')
        normalized.split('\n').forEach { line ->
            if (line.startsWith(".")) writer.write(".")
            writer.write(line)
            writer.write(CRLF)
        }
    }

    private fun failure(reply: SmtpReply, overrideKind: DeliveryFailureKind? = null): SmtpSendResult =
        SmtpSendResult(
            success = false,
            reply = reply,
            failureKind = overrideKind ?: reply.failureKind(),
            errorMessage = reply.text
        )

    companion object {
        private const val CRLF = "\r\n"

        // RFC 5322 date format ("Mon, 07 Jul 2026 01:33:00 +0000"); locale pinned so day/month
        // names never follow the host locale.
        private val RFC_5322_DATE: DateTimeFormatter =
            DateTimeFormatter.ofPattern("EEE, dd MMM yyyy HH:mm:ss Z", Locale.ENGLISH)
    }
}
