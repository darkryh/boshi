package com.ead.boshi.scheduler.health

import io.github.darkryh.katalyst.core.component.Component
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

data class SchedulerHealthSnapshot(
    val startedAtMillis: Long,
    val lastExecutionAtMillis: Long?,
    val lastSuccessAtMillis: Long?,
    val lastFailureAtMillis: Long?,
    val lastJob: String?,
    val lastFailureType: String?
) {
    fun isLive(nowMillis: Long, startupGraceMillis: Long, staleAfterMillis: Long): Boolean {
        val lastExecution = lastExecutionAtMillis
        if (lastExecution == null) {
            return nowMillis - startedAtMillis <= startupGraceMillis
        }
        if (nowMillis - lastExecution > staleAfterMillis) {
            return false
        }
        return lastFailureAtMillis == null ||
            lastSuccessAtMillis != null && lastSuccessAtMillis >= lastFailureAtMillis
    }
}

/** Thread-safe operational heartbeat shared with the readiness endpoint. */
class SchedulerRuntimeStatus : Component {
    private val startedAt = System.currentTimeMillis()
    private val lastExecutionAt = AtomicLong(0)
    private val lastSuccessAt = AtomicLong(0)
    private val lastFailureAt = AtomicLong(0)
    private val lastJob = AtomicReference<String?>(null)
    private val lastFailureType = AtomicReference<String?>(null)

    fun recordSuccess(job: String, atMillis: Long = System.currentTimeMillis()) {
        lastJob.set(job)
        lastExecutionAt.set(atMillis)
        lastSuccessAt.set(atMillis)
        lastFailureType.set(null)
    }

    fun recordFailure(job: String, error: Throwable, atMillis: Long = System.currentTimeMillis()) {
        lastJob.set(job)
        lastExecutionAt.set(atMillis)
        lastFailureAt.set(atMillis)
        lastFailureType.set(error::class.simpleName ?: "UnknownFailure")
    }

    fun snapshot(): SchedulerHealthSnapshot = SchedulerHealthSnapshot(
        startedAtMillis = startedAt,
        lastExecutionAtMillis = lastExecutionAt.get().takeIf { it > 0 },
        lastSuccessAtMillis = lastSuccessAt.get().takeIf { it > 0 },
        lastFailureAtMillis = lastFailureAt.get().takeIf { it > 0 },
        lastJob = lastJob.get(),
        lastFailureType = lastFailureType.get()
    )
}
