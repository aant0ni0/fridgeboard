package com.fridgeboard.server

import com.fridgeboard.server.database.DatabaseSettings
import com.fridgeboard.server.database.connectToDatabase
import com.fridgeboard.server.database.migrateDatabase
import com.fridgeboard.server.house.data.HouseRepository
import com.fridgeboard.server.house.routes.houseRoutes
import com.fridgeboard.server.house.service.HouseMembership
import com.fridgeboard.shared.protocol.ErrorCode
import com.fridgeboard.shared.protocol.ErrorResponse
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationStopped
import io.ktor.server.application.install
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import org.jetbrains.exposed.v1.jdbc.Database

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

    val database = Database.connect(dataSource)
    val houseRepository = HouseRepository(database)
    val houseMembership = HouseMembership(houseRepository)

    install(ContentNegotiation) {
        json()
    }
    install(StatusPages) {
        exception<BadRequestException> { call, _ ->
            val response = ErrorResponse(ErrorCode.INVALID_REQUEST, "The request body is not valid.")
            call.respond(HttpStatusCode.BadRequest, response)
        }
    }

    routing {
        get("/health") {
            call.respondText("OK")
        }
        houseRoutes(houseMembership)
    }
}
