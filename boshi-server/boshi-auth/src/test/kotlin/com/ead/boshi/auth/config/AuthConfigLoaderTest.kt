package com.ead.boshi.test.auth

import com.ead.boshi.auth.config.models.AuthConfig
import com.ead.boshi.auth.config.AuthConfigLoader
import io.github.darkryh.katalyst.core.config.ConfigProvider
import io.github.darkryh.katalyst.core.config.ConfigException
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Assertions.*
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

class AuthConfigLoaderTest {

    @Test
    fun `loads valid api key`() {
        val provider = TestConfigProvider(mapOf("authentication.api-key" to "my-super-secret-key"))
        val config = AuthConfigLoader.loadConfig(provider)
        assertEquals("my-super-secret-key", config.apiKey)
        
        // validate should not throw
        AuthConfigLoader.validate(config)
    }

    @Test
    fun `fails to load if api key is blank`() {
        val provider = TestConfigProvider(mapOf("authentication.api-key" to "   "))
        assertThrows<ConfigException> {
            AuthConfigLoader.loadConfig(provider)
        }
    }

    @Test
    fun `fails to validate if manually constructed api key is blank`() {
        val config = AuthConfig(apiKey = "   ")
        assertThrows<IllegalArgumentException> {
            AuthConfigLoader.validate(config)
        }
    }
}
