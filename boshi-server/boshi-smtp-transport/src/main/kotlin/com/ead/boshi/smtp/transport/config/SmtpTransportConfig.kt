package com.ead.boshi.smtp.transport.config

import io.github.darkryh.katalyst.config.provider.ConfigKey
import io.github.darkryh.katalyst.config.provider.ConfigPrefix

enum class TlsMode {
    None,
    StartTls,
    Implicit
}

/**
 * Outbound SMTP transport configuration, bound from the boshi.smtp.* YAML keys.
 *
 * The direct-MX values bind as flat scalars (declarative binding supports scalars only);
 * consumers read the assembled [direct] config.
 */
@ConfigPrefix("boshi.smtp")
data class SmtpTransportConfig(
    @ConfigKey("boshi.smtp.localHostname") val localHostname: String = "mail.boshi.local",
    @ConfigKey("boshi.smtp.connectTimeoutSeconds") val connectTimeoutSeconds: Int = 10,
    @ConfigKey("boshi.smtp.readTimeoutSeconds") val readTimeoutSeconds: Int = 30,
    @ConfigKey("boshi.smtp.tlsRequired") val tlsRequired: Boolean = false,
    @ConfigKey("boshi.smtp.direct.port") val directPort: Int = 25,
    @ConfigKey("boshi.smtp.direct.requireStartTls") val directRequireStartTls: Boolean = false
) {
    val direct: DirectMxConfig = DirectMxConfig(
        port = directPort,
        requireStartTls = directRequireStartTls
    )

    init {
        require(connectTimeoutSeconds > 0) { "SMTP connect timeout must be > 0" }
        require(readTimeoutSeconds > 0) { "SMTP read timeout must be > 0" }
        require(directPort in 1..65535) { "SMTP direct port must be valid" }
    }
}

data class DirectMxConfig(
    val port: Int = 25,
    val requireStartTls: Boolean = false
)
