package com.ead.boshi.smtp.server

import io.github.darkryh.katalyst.config.provider.ConfigKey
import io.github.darkryh.katalyst.config.provider.ConfigPrefix

/**
 * Inbound SMTP listener configuration, bound from the boshi.smtp.server.* YAML keys.
 */
@ConfigPrefix("boshi.smtp.server")
data class SmtpServerConfig(
    @ConfigKey("boshi.smtp.server.enabled") val enabled: Boolean = false,
    val host: String = "0.0.0.0",
    val port: Int = 25,
    @ConfigKey("boshi.smtp.server.maxMessageBytes") val maxMessageBytes: Int = 10 * 1024 * 1024
) {
    init {
        // Port 0 binds an ephemeral port (used by the runtime tests).
        require(port in 0..65535) { "SMTP server port must be valid" }
        require(maxMessageBytes > 0) { "SMTP server maxMessageBytes must be > 0" }
    }
}
