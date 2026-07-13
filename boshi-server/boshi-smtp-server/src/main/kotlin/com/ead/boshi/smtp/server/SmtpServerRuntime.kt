package com.ead.boshi.smtp.server

import io.github.darkryh.katalyst.core.component.Component
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import kotlin.concurrent.thread

class SmtpServerRuntime(
    private val config: SmtpServerConfig,
    private val sessionHandler: SmtpSessionHandler
) : Component, AutoCloseable {
    @Volatile
    private var running = false

    @Volatile
    private var socket: ServerSocket? = null

    @Volatile
    private var acceptThread: Thread? = null

    val boundPort: Int
        get() = socket?.localPort ?: 0

    val isRunning: Boolean
        get() = running

    fun start() {
        check(!running) { "SMTP server is already running" }
        val serverSocket = ServerSocket()
        serverSocket.reuseAddress = true
        serverSocket.bind(InetSocketAddress(config.host, config.port))
        socket = serverSocket
        running = true
        acceptThread = thread(name = "boshi-smtp-accept", isDaemon = true) {
            acceptLoop(serverSocket)
        }
    }

    fun stop() {
        running = false
        socket?.close()
        socket = null
        acceptThread?.join(1_000)
        acceptThread = null
    }

    override fun close() = stop()

    private fun acceptLoop(serverSocket: ServerSocket) {
        while (running) {
            try {
                handle(serverSocket.accept())
            } catch (exception: SocketException) {
                if (running) throw exception
            }
        }
    }

    private fun handle(client: Socket) {
        thread(name = "boshi-smtp-session", isDaemon = true) {
            client.use { socket ->
                val remoteHost = socket.inetAddress.hostAddress
                val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
                val writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8))
                sessionHandler.handle(reader, writer, remoteHost)
            }
        }
    }
}
