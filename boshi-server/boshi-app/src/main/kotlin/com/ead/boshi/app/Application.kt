package com.ead.boshi.app

import io.github.darkryh.katalyst.config.yaml.enableYamlConfiguration
import io.github.darkryh.katalyst.di.feature.enableServerTuning
import io.github.darkryh.katalyst.di.katalystApplication
import io.github.darkryh.katalyst.koin.KoinBeanEngine
import io.github.darkryh.katalyst.ktor.engine.netty.NettyServer
import io.github.darkryh.katalyst.migrations.extensions.enableMigrations
import io.github.darkryh.katalyst.scheduler.enableScheduler

fun main(args: Array<String>) = katalystApplication(args) {
    // Step 1: Select engine + bean engine (REQUIRED)
    engine(NettyServer)
    beanEngine(KoinBeanEngine)

    // Step 2: Enable optional features.
    // enableYamlConfiguration() installs the config source synchronously here, so this block
    // must come BEFORE database { fromConfiguration() } (which reads database.* from it).
    features {
        enableYamlConfiguration()
        enableServerTuning()        // loads ktor.deployment.* from YAML
        enableMigrations()
        enableScheduler()
    }

    // Step 3: Configure database from YAML with Hikari defaults.
    database {
        fromConfiguration()
    }

    // Step 4: Scan packages for components
    scanPackages("com.ead.boshi")
    // Production DDL is migration-owned. Katalyst executes blocking migrations before this
    // validation step, then refuses to serve traffic when the live schema still drifts from the
    // discovered Exposed tables.
    schema { validateOnStartup() }
}
