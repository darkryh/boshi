package com.ead.boshi.smtp.transport.config

import io.github.darkryh.katalyst.config.provider.ConfigKey
import io.github.darkryh.katalyst.config.provider.ConfigPrefix

/**
 * DKIM signing configuration, bound from boshi.dkim.*. A single global signing identity for
 * now, matching the app's current single-tenant, single-sending-domain shape. Signing only
 * applies when every field is present and the message's sender domain matches [domain]; a
 * missing piece or domain mismatch skips signing rather than failing delivery.
 */
@ConfigPrefix("boshi.dkim")
data class DkimConfig(
    @ConfigKey("boshi.dkim.enabled") val enabled: Boolean = false,
    @ConfigKey("boshi.dkim.defaultSelector") val selector: String = "",
    @ConfigKey("boshi.dkim.domain") val domain: String = "",
    @ConfigKey("boshi.dkim.privateKeyBase64") val privateKeyBase64: String = ""
) {
    val isConfigured: Boolean
        get() = enabled && selector.isNotBlank() && domain.isNotBlank() && privateKeyBase64.isNotBlank()
}
