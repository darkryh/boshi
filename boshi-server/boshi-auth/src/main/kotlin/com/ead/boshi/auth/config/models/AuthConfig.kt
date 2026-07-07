package com.ead.boshi.auth.config.models

import io.github.darkryh.katalyst.config.provider.ConfigKey
import io.github.darkryh.katalyst.config.provider.ConfigPrefix

/**
 * API key authentication configuration, bound from boshi.auth.apiKey.
 */
@ConfigPrefix("boshi.auth")
data class AuthConfig(
    @ConfigKey("boshi.auth.apiKey") val apiKey: String
) {
    init {
        require(apiKey.isNotBlank()) { "API key is required and cannot be blank" }
    }
}
