package com.ead.boshi.scheduler.health

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SchedulerRuntimeStatusTest {
    @Test
    fun `startup grace and successful heartbeat are live`() {
        val status = SchedulerRuntimeStatus()
        val started = status.snapshot().startedAtMillis

        assertTrue(status.snapshot().isLive(started + 1_000, startupGraceMillis = 5_000, staleAfterMillis = 10_000))

        status.recordSuccess("queued", started + 2_000)
        assertTrue(status.snapshot().isLive(started + 5_000, startupGraceMillis = 5_000, staleAfterMillis = 10_000))
        assertFalse(status.snapshot().isLive(started + 20_000, startupGraceMillis = 5_000, staleAfterMillis = 10_000))
    }

    @Test
    fun `latest failure is unhealthy until a later success`() {
        val status = SchedulerRuntimeStatus()
        val started = status.snapshot().startedAtMillis

        status.recordSuccess("queued", started + 1_000)
        status.recordFailure("queued", IllegalStateException("boom"), started + 2_000)
        assertFalse(status.snapshot().isLive(started + 3_000, startupGraceMillis = 5_000, staleAfterMillis = 10_000))

        status.recordSuccess("queued", started + 4_000)
        assertTrue(status.snapshot().isLive(started + 5_000, startupGraceMillis = 5_000, staleAfterMillis = 10_000))
    }
}
