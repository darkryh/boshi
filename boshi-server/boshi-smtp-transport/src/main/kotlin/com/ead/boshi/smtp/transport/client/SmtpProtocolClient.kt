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
    val mimeData: ByteArray? = null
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
    fun send(request: SmtpSendRequest): SmtpSendResult {
        val implicitTls = request.tlsMode == TlsMode.Implicit
        val socket = if (implicitTls) {
            (SSLSocketFactory.getDefault() as SSLSocketFactory).createSocket()
        } else {
            Socket()
        }

        return try {
            socket.soTimeout = config.readTimeoutSeconds * 1000
            socket.connect(InetSocketAddress(request.host, request.port), config.connectTimeoutSeconds * 1000)

            var activeSocket = socket
            var reader = BufferedReader(InputStreamReader(activeSocket.inputStream))
            var writer = BufferedWriter(OutputStreamWriter(activeSocket.outputStream))

            val welcome = readReply(reader)
            if (welcome.code != 220) return failure(welcome)

            var ehlo = sendCommand(reader, writer, "EHLO ${config.localHostname}")
            if (ehlo.code !in 200..299) return failure(ehlo)

            if (request.tlsMode == TlsMode.StartTls) {
                val startTls = sendCommand(reader, writer, "STARTTLS")
                if (startTls.code != 220) return failure(startTls)

                val sslSocket = (SSLSocketFactory.getDefault() as SSLSocketFactory)
                    .createSocket(activeSocket, request.host, request.port, true)
                activeSocket = sslSocket
                reader = BufferedReader(InputStreamReader(activeSocket.inputStream))
                writer = BufferedWriter(OutputStreamWriter(activeSocket.outputStream))
                ehlo = sendCommand(reader, writer, "EHLO ${config.localHostname}")
                if (ehlo.code !in 200..299) return failure(ehlo)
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

            runCatching { sendCommand(reader, writer, "QUIT") }
            SmtpSendResult(success = true, reply = accepted, failureKind = null, errorMessage = null)
        } catch (error: SocketTimeoutException) {
            SmtpSendResult(false, null, DeliveryFailureKind.Timeout, error.message)
        } catch (error: Exception) {
            SmtpSendResult(false, null, DeliveryFailureKind.ConnectionFailure, error.message)
        } finally {
            runCatching { socket.close() }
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
            val line = reader.readLine() ?: break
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
