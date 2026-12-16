package com.ead.boshi.observability

import com.ead.boshi.scheduler.health.SchedulerRuntimeStatus
import com.ead.boshi.smtp.server.SmtpServerConfig
import com.ead.boshi.smtp.server.SmtpServerRuntime
import io.github.darkryh.katalyst.config.provider.booleanOrNull
import io.github.darkryh.katalyst.config.provider.stringOrNull
import io.github.darkryh.katalyst.core.component.Component
import io.github.darkryh.katalyst.core.config.ConfigProvider
import io.github.darkryh.katalyst.database.SqlExecutor
import kotlinx.coroutines.withTimeout

data class ReadinessInspection(
    val ready: Boolean,
    val failures: List<String>,
    val components: Map<String, String>,
    val releaseRevision: String,
    val artifactSha256: String
)

class ReadinessService(
    private val config: ConfigProvider,
    private val sqlExecutor: SqlExecutor,
    private val smtpRuntime: SmtpServerRuntime,
    private val smtpConfig: SmtpServerConfig,
    private val schedulerStatus: SchedulerRuntimeStatus
) : Component {

    suspend fun inspect(production: Boolean): ReadinessInspection {
        val failures = mutableListOf<String>()
        val components = linkedMapOf<String, String>()

        val databaseReady = runCatching {
            withTimeout(DATABASE_TIMEOUT_MILLIS) {
                sqlExecutor.queryOne("SELECT 1") { row -> row.getInt(1) } == 1
            }
        }.getOrDefault(false)
        components["database"] = if (databaseReady) "READY" else "NOT_READY"
        if (!databaseReady) failures += "database connectivity check failed"

        val now = System.currentTimeMillis()
        val scheduler = schedulerStatus.snapshot()
        val schedulerReady = scheduler.isLive(now, SCHEDULER_STARTUP_GRACE_MILLIS, SCHEDULER_STALE_MILLIS)
        components["scheduler"] = when {
            schedulerReady && scheduler.lastExecutionAtMillis == null -> "STARTING"
            schedulerReady -> "READY"
            else -> "NOT_READY"
        }
        if (!schedulerReady) failures += "scheduler heartbeat is stale or its latest execution failed"

        val outbound = com.ead.boshi.application.DeliveryGate.ready
        components["outbound"] = if (outbound) "READY" else "NOT_READY"
        if (!outbound) failures += "outbound SMTP unavailable"

        val smtpReady = !smtpConfig.enabled || smtpRuntime.isRunning
        components["smtp"] = when {
            !smtpConfig.enabled -> "DISABLED"
            smtpRuntime.isRunning -> "READY:${smtpRuntime.boundPort}"
            else -> "NOT_READY"
        }
        if (!smtpReady) failures += "SMTP listener is enabled but not running"

        if (production) {
            failures += productionConfigurationFailures(config)
            components["configuration"] = if (failures.none { it.startsWith("configuration:") }) {
                "READY"
            } else {
                "NOT_READY"
            }
        }

        return ReadinessInspection(
            ready = failures.isEmpty(),
            failures = failures,
            components = components,
            releaseRevision = System.getenv("BOSHI_RELEASE_SHA") ?: "unknown",
            artifactSha256 = System.getenv("BOSHI_ARTIFACT_SHA256") ?: "unknown"
        )
    }

    private fun productionConfigurationFailures(config: ConfigProvider): List<String> = buildList {
        if ((config.stringOrNull("boshi.auth.apiKey") ?: "12345") == "12345") {
            add("configuration: boshi.auth.apiKey must not use the default development value")
        }
        if ((config.stringOrNull("boshi.admin.apiKey") ?: "admin-dev-key") == "admin-dev-key") {
            add("configuration: boshi.admin.apiKey must not use the default development value")
        }
        if ((config.stringOrNull("boshi.smtp.localHostname") ?: "mail.boshi.local") == "mail.boshi.local") {
            add("configuration: boshi.smtp.localHostname must be a real production hostname")
        }
        val dkimEnabled = config.booleanOrNull("boshi.dkim.enabled") ?: false
        if (dkimEnabled && config.stringOrNull("boshi.dkim.defaultSelector").isNullOrBlank()) {
            add("configuration: boshi.dkim.defaultSelector is required when DKIM is enabled")
        }
        if (dkimEnabled && config.stringOrNull("boshi.dkim.domain").isNullOrBlank()) {
            add("configuration: boshi.dkim.domain is required when DKIM is enabled")
        }
        if (dkimEnabled && config.stringOrNull("boshi.dkim.privateKeyBase64").isNullOrBlank()) {
            add("configuration: boshi.dkim.privateKeyBase64 is required when DKIM is enabled")
        }
    }

    companion object {
        const val DATABASE_TIMEOUT_MILLIS = 3_000L
        const val SCHEDULER_STARTUP_GRACE_MILLIS = 120_000L
        const val SCHEDULER_STALE_MILLIS = 90_000L
    }
}
