package com.ead.boshi.storage.migrations

import io.github.darkryh.katalyst.database.DatabaseFactory
import io.github.darkryh.katalyst.di.KatalystFeaturesBuilder
import io.github.darkryh.katalyst.di.feature.KatalystBeanContext
import io.github.darkryh.katalyst.di.feature.KatalystFeature

// RC1 discovers migrations. Verify the exact mail catalog after migration as well.
class MailSchemaChecks : KatalystFeature {
    override val id = "boshi-schema-checks"

    override fun onReady(context: KatalystBeanContext) {
        BoshiSchemaValidator.validate(context.get<DatabaseFactory>())
    }
}

fun KatalystFeaturesBuilder.verifyMailSchema() = feature(MailSchemaChecks())
