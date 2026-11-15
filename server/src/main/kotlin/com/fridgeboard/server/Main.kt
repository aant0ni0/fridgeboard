package com.fridgeboard.server

import com.fridgeboard.server.database.DatabaseSettings
import com.fridgeboard.server.database.connectToDatabase
import com.fridgeboard.server.database.migrateDatabase
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationStopped
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing

private const val SERVER_PORT = 8080

fun main() {
    val databaseSettings = DatabaseSettings.fromEnvironment()
    // "0.0.0.0" makes the server reachable from phones on the same network, not only from this computer.
    embeddedServer(Netty, port = SERVER_PORT, host = "0.0.0.0") { module(databaseSettings) }
        .start(wait = true)
}

fun Application.module(databaseSettings: DatabaseSettings) {
    val dataSource = connectToDatabase(databaseSettings)
    migrateDatabase(dataSource)
    monitor.subscribe(ApplicationStopped) {
        dataSource.close()
    }

    routing {
        get("/health") {
            call.respondText("OK")
        }
    }
}
