package com.ead.playground

import io.github.darkryh.katalyst.config.provider.ConfigPrefix
import io.github.darkryh.katalyst.core.component.Service
import io.github.darkryh.katalyst.database.SqlExecutor
import io.github.darkryh.katalyst.transactions.manager.DatabaseTransactionManager
import io.github.darkryh.katalyst.transactions.config.TransactionConfig
import io.github.darkryh.katalyst.transactions.config.TransactionIsolationLevel
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.UUID
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

data class Receipt(val id: UUID, val remaining: Int, val reset: Long)
data class Job(val id: UUID, val recipient: String, val attempt: Int) {
    override fun toString() = "Job(id=$id, attempt=$attempt)"
}

enum class DeliveryOutcome { ACCEPTED, RETRY, BOUNCE, UNKNOWN, FAILED }

class Quota(val reset: Long) : Exception()
class Conflict : Exception()
class Suppressed : Exception()

@ConfigPrefix("demo")
data class DemoConfig(val secret: String) {
    override fun toString() = "DemoConfig(redacted)"
}

class DemoStore(
    private val sql: SqlExecutor,
    override val transactionManager: DatabaseTransactionManager,
    config: DemoConfig
) : Service {
    private val key = SecretKeySpec(config.secret.toByteArray().also { require(it.size >= 32) }, "HmacSHA256")

    private fun digest(value: String) = Mac.getInstance("HmacSHA256").run {
        init(key)
        java.util.HexFormat.of().formatHex(doFinal(value.toByteArray()))
    }

    private suspend fun update(query: String, vararg args: Any) =
        sql.executeUpdate(query, args.toList())

    // At most 50 accepts/day. Serialize the short admission decision across replicas.
    // READ_COMMITTED ensures the next statement sees the winner after waiting for the lock.
    private val readCommitted = TransactionConfig(isolationLevel = TransactionIsolationLevel.READ_COMMITTED)

    suspend fun enqueue(network: String, recipient: String, request: UUID): Receipt = transaction(config = readCommitted) {
        val token = digest("request:$network:$request")
        val target = digest("recipient:$recipient")
        sql.queryOne("SELECT pg_advisory_xact_lock(42731002)") { Unit }
        val previous = sql.queryOne(
            "SELECT id,target,remaining,reset_at FROM demo_jobs WHERE request_key=?", listOf(token)
        ) { row ->
            row.getString("target") to Receipt(row.getObject("id", UUID::class.java),
                row.getInt("remaining"), row.getLong("reset_at"))
        }
        if (previous != null) {
            if (previous.first != target) return@transaction Result.failure<Receipt>(Conflict())
            return@transaction Result.success(previous.second)
        }
        if (sql.queryOne("SELECT 1 FROM demo_suppression WHERE target=?", listOf(target)) { true } == true) {
            return@transaction Result.failure<Receipt>(Suppressed())
        }
        val day = checkNotNull(sql.queryOne("SELECT (clock_timestamp() AT TIME ZONE 'UTC')::date") {
            it.getObject(1, LocalDate::class.java)
        })
        val reset = day.plusDays(1).atStartOfDay().toEpochSecond(ZoneOffset.UTC)
        // The queue doubles as the admission ledger. Failed delivery never refunds a send.
        val source = digest("network:$day:$network")
        val remaining = checkNotNull(sql.queryOne("""
            SELECT LEAST(50 - count(*), 2 - count(*) FILTER (WHERE target=?),
                2 - count(*) FILTER (WHERE source_hash=?)) FROM demo_jobs WHERE reset_at=?
        """, listOf(target, source, reset)) { it.getInt(1) })
        if (remaining <= 0) return@transaction Result.failure<Receipt>(Quota(reset))
        val id = UUID.randomUUID()
        update("""INSERT INTO demo_jobs(id,request_key,target,recipient,remaining,reset_at,source_hash)
            VALUES (?,?,?,?,?,?,?)""", id, token, target, recipient, remaining - 1, reset, source)
        Result.success(Receipt(id, remaining - 1, reset))
    }.getOrThrow()

    // Under repeatable read, even a skipped row can cause a serialization failure.
    suspend fun claim(): Job? = transaction(config = readCommitted) {
        sql.queryOne("""
            UPDATE demo_jobs SET state='sending', attempts=attempts+1, due=now()
            WHERE id=(SELECT id FROM demo_jobs j WHERE state='queued' AND due<=now()
                AND NOT EXISTS (SELECT 1 FROM demo_suppression b WHERE b.target=j.target)
                ORDER BY due LIMIT 1 FOR UPDATE SKIP LOCKED)
            RETURNING id,recipient,attempts
        """) { Job(it.getObject(1, UUID::class.java), it.getString(2), it.getInt(3)) }
    }

    suspend fun finish(job: Job, outcome: DeliveryOutcome) = transaction {
        val retry = outcome == DeliveryOutcome.RETRY && job.attempt < 3
        if (outcome == DeliveryOutcome.BOUNCE) {
            update("INSERT INTO demo_suppression SELECT target FROM demo_jobs WHERE id=? ON CONFLICT DO NOTHING", job.id)
        }
        update("""UPDATE demo_jobs SET state=?, recipient=CASE WHEN ? THEN recipient END,
            due=now()+interval '5 minutes' WHERE id=? AND state='sending'""",
            if (retry) "queued" else if (outcome == DeliveryOutcome.RETRY) "failed" else outcome.name.lowercase(), retry, job.id)
    }

    suspend fun maintain() = transaction {
        // A lost connection after DATA is ambiguous. Never replay a possibly accepted message.
        update("""UPDATE demo_jobs SET state='unknown',recipient=NULL
            WHERE state='sending' AND due < now()-interval '10 minutes'""")
        update("DELETE FROM demo_jobs WHERE created < now()-interval '48 hours'")
    }
}
