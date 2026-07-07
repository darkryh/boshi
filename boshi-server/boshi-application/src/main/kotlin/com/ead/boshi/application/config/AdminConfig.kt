package com.ead.boshi.application.config

import io.github.darkryh.katalyst.config.provider.ConfigKey
import io.github.darkryh.katalyst.config.provider.ConfigPrefix

@ConfigPrefix("boshi.admin")
data class AdminConfig(
    @ConfigKey("boshi.admin.apiKey") val apiKey: String = "admin-dev-key"
) {
    init {
        require(apiKey.isNotBlank()) { "Admin API key is required" }
    }
}
