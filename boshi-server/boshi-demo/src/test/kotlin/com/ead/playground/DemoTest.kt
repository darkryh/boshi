package com.ead.playground

import io.github.darkryh.katalyst.config.DatabaseConfig
import io.github.darkryh.katalyst.database.DatabaseFactory
import io.github.darkryh.katalyst.migrations.options.MigrationOptions
import io.github.darkryh.katalyst.migrations.runner.MigrationRunner
import io.github.darkryh.katalyst.transactions.manager.DatabaseTransactionManager
import java.net.InetAddress
import java.sql.DriverManager
import java.util.UUID
import kotlinx.coroutines.*
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.testcontainers.containers.PostgreSQLContainer

class DemoTest {
    @Test
    fun addressPolicy() {
        for (ip in listOf("0.0.0.0", "127.0.0.1", "10.1.2.3", "169.254.169.254", "192.168.0.1",
            "100.64.0.1", "::1", "fc00::1", "fe80::1", "::ffff:127.0.0.1", "2001:db8::1", "64:ff9b::1")) {
            assertFalse(publicDestination(InetAddress.ofLiteral(ip)), ip)
        }
        assertTrue(publicDestination(InetAddress.ofLiteral("8.8.8.8")))
        assertEquals(network("2001:db8:1::2"), network("2001:db8:1::3"))
        assertEquals(network("127.0.0.1"), network("::ffff:127.0.0.1"))
        assertThrows(IllegalArgumentException::class.java) { network("192.0.2.1,192.0.2.2") }
        for (address in listOf("a@localhost", "a@example.com\r\nBcc:b@test.org", "a@x.org,b@x.org", ".a@test.org")) {
            assertThrows(IllegalArgumentException::class.java) { mailbox(address) }
        }
    }

    @Test
    fun atomicQuotaAndQueue() {
        PostgreSQLContainer<Nothing>(org.testcontainers.utility.DockerImageName.parse("postgres:17-alpine")).use { db ->
            db.start()
            fun connect() = DriverManager.getConnection(db.jdbcUrl, db.username, db.password)
            val factory = DatabaseFactory.create(DatabaseConfig(
                url = db.jdbcUrl, driver = db.driverClassName, username = db.username, password = db.password
            ))
            try {
                MigrationRunner(factory, MigrationOptions()).runMigrations(listOf(DemoSchema()))
                fun instance() = DemoStore(factory.createSqlExecutor(), DatabaseTransactionManager(factory.database),
                    DemoConfig("x".repeat(32)))
                runBlocking {
                    val stores = listOf(instance(), instance())
                    val accepted = (1..20).map { i -> async(Dispatchers.IO) {
                        try {
                            stores[i % 2].enqueue("a", "test$i@example.com", UUID(0,i.toLong()))
                        } catch (_: Quota) { null }
                    } }.awaitAll().filterNotNull()
                    assertEquals(2, accepted.size)
                    val store = instance()
                    val id = UUID.randomUUID()
                    suspend fun submit() = store.enqueue("b", "b@example.com", id)
                    assertEquals(submit(), submit())
                    assertInstanceOf(Conflict::class.java, runCatching { store.enqueue("b", "other@example.com", id) }.exceptionOrNull())
                    store.enqueue("c", "b@example.com", UUID.randomUUID())
                    assertInstanceOf(Quota::class.java, runCatching { store.enqueue("d", "b@example.com", UUID.randomUUID()) }.exceptionOrNull())
                    val jobs = (0 until 8).map { i ->
                        async(Dispatchers.IO) { stores[i % 2].claim() }
                    }.awaitAll().filterNotNull()
                    assertEquals(4, jobs.map { it.id }.distinct().size)
                    assertNull(store.claim())
                    store.finish(jobs.last(), DeliveryOutcome.BOUNCE)
                    assertInstanceOf(Suppressed::class.java, runCatching { store.enqueue("d", jobs.last().recipient, UUID.randomUUID()) }.exceptionOrNull())
                    connect().use { it.createStatement().use { s ->
                        s.executeQuery("SELECT count(*) FROM demo_jobs").use { r ->
                            assertTrue(r.next())
                            assertEquals(4, r.getInt(1))
                        }
                        s.executeUpdate("UPDATE demo_jobs SET reset_at=reset_at-86400")
                    } }
                    val sharedKey = UUID.randomUUID()
                    val repeated = stores.map { replica ->
                        async(Dispatchers.IO) { replica.enqueue("a", "new@example.com", sharedKey) }
                    }.awaitAll()
                    assertEquals(repeated.first(), repeated.last())
                    assertEquals(1, repeated.first().remaining)
                    val queued = requireNotNull(store.claim())
                    store.finish(queued, DeliveryOutcome.RETRY)
                    assertNull(store.claim())
                    connect().use { connection ->
                        connection.createStatement().use { statement ->
                            statement.executeUpdate("UPDATE demo_jobs SET due=now() WHERE state='queued'")
                        }
                    }
                    assertEquals(2, store.claim()?.attempt)
                    for (i in 1..49) store.enqueue("net$i", "cap$i@example.org", UUID.randomUUID())
                    assertInstanceOf(Quota::class.java, runCatching {
                        store.enqueue("other", "other@example.org", UUID.randomUUID())
                    }.exceptionOrNull())
                }
            } finally {
                factory.close()
            }
        }
    }
}
