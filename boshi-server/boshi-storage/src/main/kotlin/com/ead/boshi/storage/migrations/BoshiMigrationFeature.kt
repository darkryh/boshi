package com.ead.boshi.storage.migrations

import io.github.darkryh.katalyst.database.DatabaseFactory
import io.github.darkryh.katalyst.di.KatalystFeaturesBuilder
import io.github.darkryh.katalyst.di.feature.KatalystBeanContext
import io.github.darkryh.katalyst.di.feature.KatalystFeature
import io.github.darkryh.katalyst.di.feature.katalystBeanModule
import io.github.darkryh.katalyst.migrations.KatalystMigration
import io.github.darkryh.katalyst.migrations.options.MigrationOptions
import io.github.darkryh.katalyst.migrations.runner.MigrationRunner

/**
 * Explicit production migration catalog.
 *
 * Katalyst alpha04 discovers migration implementations but registers them only by their concrete
 * type, while its stock migration feature resolves the [KatalystMigration] interface. Keeping the
 * catalog here makes execution deterministic until that framework mismatch is fixed upstream.
 */
object BoshiMigrationCatalog {
    fun migrations(): List<KatalystMigration> = listOf(
        V1BaselineMailSchema()
    )
}

class BoshiMigrationFeature(
    private val options: MigrationOptions = MigrationOptions()
) : KatalystFeature {
    override val id: String = "boshi-migrations"

    override fun provideBeanModules() = listOf(
        katalystBeanModule {
            single { options }
            single { MigrationRunner(get(), options) }
        }
    )

    override fun onReady(context: KatalystBeanContext) {
        val migrations = BoshiMigrationCatalog.migrations()
        check(migrations.isNotEmpty()) { "Boshi migration catalog must not be empty" }

        context.get<MigrationRunner>().runMigrations(migrations)
        BoshiSchemaValidator.validate(context.get<DatabaseFactory>())
    }
}

fun KatalystFeaturesBuilder.enableBoshiMigrations(
    configure: MigrationOptions.() -> Unit = {}
): KatalystFeaturesBuilder = feature(BoshiMigrationFeature(MigrationOptions().apply(configure)))
