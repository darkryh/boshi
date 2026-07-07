package com.ead.boshi.test.auth

import com.ead.boshi.auth.config.models.AuthConfig
import io.github.darkryh.katalyst.config.provider.ConfigBinder
import io.github.darkryh.katalyst.core.config.ConfigException
import io.github.darkryh.katalyst.core.config.ConfigProvider
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.assertThrows

class TestConfigProvider(private val values: Map<String, Any>) : ConfigProvider {
    override fun getString(key: String, default: String): String = values[key]?.toString() ?: default
    override fun getInt(key: String, default: Int): Int = values[key] as? Int ?: default
    override fun getLong(key: String, default: Long): Long = values[key] as? Long ?: default
    override fun getBoolean(key: String, default: Boolean): Boolean = values[key] as? Boolean ?: default

    @Suppress("UNCHECKED_CAST")
    override fun getList(key: String, default: List<String>): List<String> = values[key] as? List<String> ?: default
    override fun getAllKeys(): Set<String> = values.keys

    @Suppress("UNCHECKED_CAST")
    override fun <T> get(key: String, defaultValue: T?): T? = (values[key] as? T) ?: defaultValue
    override fun hasKey(key: String): Boolean = values.containsKey(key)
}

class AuthConfigTest {

    @Test
    fun `binds valid api key`() {
        val provider = TestConfigProvider(mapOf("boshi.auth.apiKey" to "my-super-secret-key"))
        val config = ConfigBinder.bind(AuthConfig::class, provider) as AuthConfig
        assertEquals("my-super-secret-key", config.apiKey)
    }

    @Test
    fun `fails to bind when api key is missing`() {
        assertThrows<ConfigException> {
            ConfigBinder.bind(AuthConfig::class, TestConfigProvider(emptyMap()))
        }
    }

    @Test
    fun `fails to bind when api key is blank`() {
        val provider = TestConfigProvider(mapOf("boshi.auth.apiKey" to "   "))
        assertThrows<ConfigException> {
            ConfigBinder.bind(AuthConfig::class, provider)
        }
    }

    @Test
    fun `fails to construct blank api key directly`() {
        assertThrows<IllegalArgumentException> {
            AuthConfig(apiKey = "   ")
        }
    }
}
