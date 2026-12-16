package com.ead.boshi.smtp.server

import com.ead.boshi.application.usecases.SubmitEmailCommand
import com.ead.boshi.application.usecases.EmailContentCommand
import io.github.darkryh.katalyst.core.component.Component
import kotlinx.coroutines.runBlocking
import java.io.BufferedReader
import java.io.BufferedWriter

class SmtpSessionHandler(
    private val config: SmtpServerConfig,
    private val submitter: InboundMessageSubmitter
) : Component {
    fun handle(reader: BufferedReader, writer: BufferedWriter, remoteHost: String) {
        val state = SessionState()
        reply(writer, 220, "boshi smtp ready")

        while (true) {
            val line = reader.readLine() ?: return
            val upper = line.uppercase()
            when {
                upper.startsWith("HELO ") || upper.startsWith("EHLO ") -> reply(writer, 250, "boshi")
                upper == "NOOP" -> reply(writer, 250, "OK")
                upper == "RSET" -> {
                    state.reset()
                    reply(writer, 250, "OK")
                }
                upper == "QUIT" -> {
                    reply(writer, 221, "bye")
                    return
                }
                upper.startsWith("MAIL FROM:") -> {
                    state.sender = extractAddress(line)
                    state.recipients.clear()
                    reply(writer, 250, "sender ok")
                }
                upper.startsWith("RCPT TO:") -> {
                    val recipient = extractAddress(line)
                    if (recipient.isBlank()) reply(writer, 501, "invalid recipient") else {
                        state.recipients += recipient
                        reply(writer, 250, "recipient ok")
                    }
                }
                upper == "DATA" -> handleData(reader, writer, state, remoteHost)
                else -> reply(writer, 502, "command not implemented")
            }
        }
    }

    private fun handleData(
        reader: BufferedReader,
        writer: BufferedWriter,
        state: SessionState,
        remoteHost: String
    ) {
        val sender = state.sender
        if (sender.isNullOrBlank()) {
            reply(writer, 503, "MAIL FROM required")
            return
        }
        if (state.recipients.isEmpty()) {
            reply(writer, 503, "RCPT TO required")
            return
        }

        reply(writer, 354, "end with <CRLF>.<CRLF>")
        val data = StringBuilder()
        while (true) {
            val line = reader.readLine() ?: return
            if (line == ".") break
            data.appendLine(if (line.startsWith("..")) line.drop(1) else line)
            if (data.length > config.maxMessageBytes) {
                reply(writer, 552, "message too large")
                state.reset()
                return
            }
        }

        if (!com.ead.boshi.application.DeliveryGate.ready) {
            reply(writer, 451, "delivery temporarily unavailable")
            state.reset()
            return
        }
        val parsed = parseMessage(data.toString())
        val messageId = runBlocking {
            submitter.submit(
                SubmitEmailCommand(
                    from = sender,
                    to = state.recipients.toList(),
                    content = EmailContentCommand(
                        subject = parsed.subject.ifBlank { "(no subject)" },
                        html = parsed.body.ifBlank { parsed.subject.ifBlank { "(empty)" } },
                        text = parsed.body
                    ),
                    sourceIp = remoteHost
                )
            )
        }
        state.reset()
        reply(writer, 250, "queued $messageId")
    }

    private fun parseMessage(raw: String): ParsedMessage {
        val normalized = raw.replace("\r\n", "\n")
        val parts = normalized.split("\n\n", limit = 2)
        val headers = parts.firstOrNull().orEmpty().lineSequence()
        val subject = headers.firstOrNull { it.startsWith("Subject:", ignoreCase = true) }
            ?.substringAfter(":")
            ?.trim()
            .orEmpty()
        return ParsedMessage(subject = subject, body = parts.getOrElse(1) { "" }.trim())
    }

    private fun extractAddress(line: String): String =
        line.substringAfter(":").trim().removePrefix("<").removeSuffix(">")

    private fun reply(writer: BufferedWriter, code: Int, message: String) {
        writer.write("$code $message\r\n")
        writer.flush()
    }

    private data class ParsedMessage(
        val subject: String,
        val body: String
    )

    private class SessionState {
        var sender: String? = null
        val recipients = mutableListOf<String>()
        fun reset() {
            sender = null
            recipients.clear()
        }
    }
}
