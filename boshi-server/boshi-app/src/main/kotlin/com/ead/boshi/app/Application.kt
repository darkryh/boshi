package com.ead.boshi.app

import com.ead.boshi.smtp.transport.Outbound
import com.ead.boshi.storage.migrations.verifyMailSchema
import io.github.darkryh.katalyst.config.yaml.enableYamlConfiguration
import io.github.darkryh.katalyst.di.feature.enableServerTuning
import io.github.darkryh.katalyst.di.katalystApplication
import io.github.darkryh.katalyst.koin.KoinBeanEngine
import io.github.darkryh.katalyst.ktor.engine.netty.NettyServer
import io.github.darkryh.katalyst.migrations.extensions.enableMigrations
import io.github.darkryh.katalyst.scheduler.enableScheduler

fun main(args: Array<String>) {
    Outbound.start()
    if (!Outbound.sink) {
        val apiKey = System.getenv("BOSHI_API_KEY")
        val adminKey = System.getenv("BOSHI_ADMIN_API_KEY")
        require(!apiKey.isNullOrBlank() && apiKey != "12345") { "Set BOSHI_API_KEY" }
        require(!adminKey.isNullOrBlank() && adminKey != "admin-dev-key" && adminKey != apiKey) {
            "Set a separate BOSHI_ADMIN_API_KEY"
        }
    }
    katalystApplication(args) {
        engine(NettyServer)
        beanEngine(KoinBeanEngine)

        // enableYamlConfiguration() installs the config source synchronously here, so this block
        // must come BEFORE database { fromConfiguration() } (which reads database.* from it).
        features {
            enableYamlConfiguration()
            enableServerTuning()
            enableMigrations()
            verifyMailSchema()
            enableScheduler()
        }

        database {
            fromConfiguration()
        }

        scanPackages("com.ead.boshi")
        // MailSchemaChecks also validates the schema-qualified sequence catalog.
        schema { none() }
    }
}
