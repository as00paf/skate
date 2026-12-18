package com.pafoid.skate.online

import com.pafoid.skate.online.api.onlineModule
import com.pafoid.skate.online.store.JdbcSettings
import com.pafoid.skate.online.store.MemoryStore
import com.pafoid.skate.online.store.Migrations
import com.pafoid.skate.online.store.PostgresStore
import com.pafoid.skate.online.store.Store
import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import org.slf4j.LoggerFactory

private const val POOL_SIZE = 5

fun main() {
    val log = LoggerFactory.getLogger("online")
    val settings = ServiceSettings.fromEnv(System.getenv())
    val store: Store = settings.databaseUrl?.let { url ->
        val jdbc = JdbcSettings.parse(url)
        log.info("Database: {}", jdbc)
        val dataSource = HikariDataSource(
            HikariConfig().apply {
                jdbcUrl = jdbc.url
                username = jdbc.user
                password = jdbc.password
                maximumPoolSize = POOL_SIZE
            },
        )
        val applied = Migrations.apply(dataSource)
        if (applied.isNotEmpty()) log.info("Applied schema migrations {}", applied)
        PostgresStore(dataSource)
    } ?: MemoryStore().also { log.warn("No DATABASE_URL: scores and installs live in memory and vanish on restart.") }
    val service = OnlineService(store, adminToken = settings.adminToken, clientIp = settings.clientIp)
    if (!service.adminEnabled) {
        log.warn("No ADMIN_TOKEN of at least ${OnlineService.MIN_ADMIN_TOKEN} characters: admin routes are off.")
    }
    embeddedServer(Netty, port = settings.port, host = "0.0.0.0") { onlineModule(service) }.start(wait = true)
}
