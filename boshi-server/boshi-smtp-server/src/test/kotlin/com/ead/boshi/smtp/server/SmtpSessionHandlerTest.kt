package com.ead.boshi.smtp.server

import com.ead.boshi.application.usecases.SubmitEmailCommand
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.StringReader
import java.io.StringWriter

class SmtpSessionHandlerTest {
    @Test
    fun `smtp session accepts message and submits command`() {
        val submitter = RecordingSubmitter()
        val output = StringWriter()
        val input = """
            EHLO client.example.com
            MAIL FROM:<sender@example.com>
            RCPT TO:<recipient@example.com>
            DATA
            Subject: Hello

            Body text
            .
            QUIT
        """.trimIndent()

        SmtpSessionHandler(SmtpServerConfig(maxMessageBytes = 1024), submitter)
            .handle(BufferedReader(StringReader(input)), BufferedWriter(output), "127.0.0.1")

        assertTrue(output.toString().contains("250 queued inbound-1"))
        assertEquals("sender@example.com", submitter.commands.single().from)
        assertEquals(listOf("recipient@example.com"), submitter.commands.single().to)
        assertEquals("Hello", submitter.commands.single().subject)
    }

    @Test
    fun `data before recipient is rejected`() {
        val output = StringWriter()
        val input = """
            EHLO client.example.com
            MAIL FROM:<sender@example.com>
            DATA
            QUIT
        """.trimIndent()

        SmtpSessionHandler(SmtpServerConfig(maxMessageBytes = 1024), RecordingSubmitter())
            .handle(BufferedReader(StringReader(input)), BufferedWriter(output), "127.0.0.1")

        assertTrue(output.toString().contains("503 RCPT TO required"))
    }
}

private class RecordingSubmitter : InboundMessageSubmitter {
    val commands = mutableListOf<SubmitEmailCommand>()
    override suspend fun submit(command: SubmitEmailCommand): String {
        commands += command
        return "inbound-1"
    }
}
