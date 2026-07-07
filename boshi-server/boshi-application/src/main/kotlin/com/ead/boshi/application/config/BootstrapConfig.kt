package com.ead.boshi.application.config

import io.github.darkryh.katalyst.config.provider.ConfigKey
import io.github.darkryh.katalyst.config.provider.ConfigPrefix

@ConfigPrefix("boshi.bootstrap")
data class BootstrapConfig(
    @ConfigKey("boshi.bootstrap.projectId") val projectId: String = "default",
    @ConfigKey("boshi.bootstrap.projectKey") val projectKey: String = "default",
    @ConfigKey("boshi.bootstrap.projectName") val projectName: String = "Default Project",
    @ConfigKey("boshi.bootstrap.apiKey") val apiKey: String = "12345",
    @ConfigKey("boshi.bootstrap.senderDomain") val senderDomain: String = "example.com"
)
