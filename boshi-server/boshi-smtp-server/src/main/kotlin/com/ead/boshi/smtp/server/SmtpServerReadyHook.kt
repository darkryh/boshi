package com.ead.boshi.smtp.server

import io.github.darkryh.katalyst.core.component.Component
import io.github.darkryh.katalyst.di.lifecycle.ReadyHook
import org.slf4j.LoggerFactory

/**
 * Starts the inbound SMTP listener once the runtime is ready for traffic.
 *
 * SmtpServerRuntime is a plain component; without this hook nothing ever calls
 * start() and the SMTP port is never bound. Implements Component because hook
 * interfaces are not discovery roots — only discovered components that also
 * implement ReadyHook get registered with the ready-hook lifecycle.
 */
class SmtpServerReadyHook(
    private val runtime: SmtpServerRuntime,
    private val config: SmtpServerConfig
) : Component, ReadyHook {
    private val logger = LoggerFactory.getLogger(this::class.java)

    override suspend fun onReady() {
        if (!config.enabled) {
            logger.info("SMTP server listener disabled")
            return
        }
        // Hook instances are deduplicated by class in the registry, so an in-JVM
        // restart (tests) can invoke a hook whose runtime is already listening.
        if (runtime.isRunning) {
            logger.info("SMTP server already listening on port {}", runtime.boundPort)
            return
        }
        runtime.start()
        logger.info("SMTP server listening on {}:{}", config.host, runtime.boundPort)
    }
}
