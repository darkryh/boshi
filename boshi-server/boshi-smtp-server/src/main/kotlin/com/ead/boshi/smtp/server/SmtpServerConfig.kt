package com.ead.boshi.smtp.server

import io.github.darkryh.katalyst.config.provider.AutomaticServiceConfigLoader
import io.github.darkryh.katalyst.config.provider.intOrNull
import io.github.darkryh.katalyst.config.provider.stringOrNull
import io.github.darkryh.katalyst.core.config.ConfigProvider
import kotlin.reflect.KClass

data class SmtpServerConfig(
    val host: String = "0.0.0.0",
    val port: Int = 25,
    val maxMessageBytes: Int = 10 * 1024 * 1024
)

object SmtpServerConfigLoader : AutomaticServiceConfigLoader<SmtpServerConfig> {
    override val configType: KClass<SmtpServerConfig> = SmtpServerConfig::class

    override fun loadConfig(provider: ConfigProvider): SmtpServerConfig =
        SmtpServerConfig(
            host = provider.stringOrNull("boshi.smtp.server.host") ?: "0.0.0.0",
            port = provider.intOrNull("boshi.smtp.server.port") ?: 25,
            maxMessageBytes = provider.intOrNull("boshi.smtp.server.maxMessageBytes") ?: 10 * 1024 * 1024
        )

    override fun validate(config: SmtpServerConfig) {
        require(config.port in 1..65535) { "SMTP server port must be valid" }
        require(config.maxMessageBytes > 0) { "SMTP server maxMessageBytes must be > 0" }
    }
}
