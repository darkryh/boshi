package com.ead.boshi.smtp.server

import com.ead.boshi.application.usecases.SubmitEmailCommand
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.Socket

class SmtpServerRuntimeTest {
    @Test
    fun `runtime accepts smtp connection on bound port`() {
        val submitter = RuntimeRecordingSubmitter()
        val runtime = SmtpServerRuntime(
            config = SmtpServerConfig(host = "127.0.0.1", port = 0, maxMessageBytes = 1024),
            sessionHandler = SmtpSessionHandler(SmtpServerConfig(maxMessageBytes = 1024), submitter)
        )

        try {
            runtime.start()
            Socket("127.0.0.1", runtime.boundPort).use { socket ->
                socket.soTimeout = 2_000
                val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
                val writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8))

                assertTrue(reader.readLine().startsWith("220 "))
                send(writer, "EHLO client.example.com")
                assertTrue(reader.readLine().startsWith("250 "))
                send(writer, "MAIL FROM:<sender@example.com>")
                assertTrue(reader.readLine().startsWith("250 "))
                send(writer, "RCPT TO:<recipient@example.com>")
                assertTrue(reader.readLine().startsWith("250 "))
                send(writer, "DATA")
                assertTrue(reader.readLine().startsWith("354 "))
                send(writer, "Subject: Runtime")
                send(writer, "")
                send(writer, "Body")
                send(writer, ".")
                assertTrue(reader.readLine().startsWith("250 queued runtime-inbound-1"))
                send(writer, "QUIT")
                assertTrue(reader.readLine().startsWith("221 "))
            }
        } finally {
            runtime.stop()
        }

        assertEquals("sender@example.com", submitter.commands.single().from)
        assertEquals(listOf("recipient@example.com"), submitter.commands.single().to)
        assertEquals("Runtime", submitter.commands.single().subject)
    }

    private fun send(writer: BufferedWriter, line: String) {
        writer.write(line)
        writer.write("\r\n")
        writer.flush()
    }
}

private class RuntimeRecordingSubmitter : InboundMessageSubmitter {
    val commands = mutableListOf<SubmitEmailCommand>()

    override suspend fun submit(command: SubmitEmailCommand): String {
        commands += command
        return "runtime-inbound-1"
    }
}
