package com.ead.boshi.smtp.transport.config

import io.github.darkryh.katalyst.config.provider.AutomaticServiceConfigLoader
import io.github.darkryh.katalyst.config.provider.boolean
import io.github.darkryh.katalyst.config.provider.intOrNull
import io.github.darkryh.katalyst.config.provider.stringOrNull
import io.github.darkryh.katalyst.core.config.ConfigProvider
import kotlin.reflect.KClass

enum class TlsMode {
    None,
    StartTls,
    Implicit
}

data class SmtpTransportConfig(
    val localHostname: String = "mail.boshi.local",
    val connectTimeoutSeconds: Int = 10,
    val readTimeoutSeconds: Int = 30,
    val tlsRequired: Boolean = false,
    val direct: DirectMxConfig = DirectMxConfig()
)

data class DirectMxConfig(
    val port: Int = 25,
    val requireStartTls: Boolean = false
)

object SmtpTransportConfigLoader : AutomaticServiceConfigLoader<SmtpTransportConfig> {
    override val configType: KClass<SmtpTransportConfig> = SmtpTransportConfig::class

    override fun loadConfig(provider: ConfigProvider): SmtpTransportConfig =
        SmtpTransportConfig(
            localHostname = provider.stringOrNull("boshi.smtp.localHostname")
                ?: provider.stringOrNull("smtp.localHostname")
                ?: "mail.boshi.local",
            connectTimeoutSeconds = provider.intOrNull("boshi.smtp.connectTimeoutSeconds")
                ?: provider.intOrNull("smtp.connectionTimeoutSeconds")
                ?: 10,
            readTimeoutSeconds = provider.intOrNull("boshi.smtp.readTimeoutSeconds")
                ?: provider.intOrNull("smtp.readTimeoutSeconds")
                ?: 30,
            tlsRequired = provider.boolean("boshi.smtp.tlsRequired", default = false),
            direct = DirectMxConfig(
                port = provider.intOrNull("boshi.smtp.direct.port") ?: 25,
                requireStartTls = provider.boolean("boshi.smtp.direct.requireStartTls", default = false)
            )
        )

    override fun validate(config: SmtpTransportConfig) {
        require(config.connectTimeoutSeconds > 0) { "SMTP connect timeout must be > 0" }
        require(config.readTimeoutSeconds > 0) { "SMTP read timeout must be > 0" }
        require(config.direct.port in 1..65535) { "SMTP direct port must be valid" }
    }
}
