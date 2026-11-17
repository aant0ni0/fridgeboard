package com.fridgeboard.server

import com.fridgeboard.server.database.DatabaseSettings
import com.fridgeboard.server.database.connectToDatabase
import com.fridgeboard.server.database.migrateDatabase
import com.fridgeboard.server.house.data.HouseRepository
import com.fridgeboard.server.house.routes.houseRoutes
import com.fridgeboard.server.house.routes.registerHouseRateLimits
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
import io.ktor.server.plugins.PayloadTooLargeException
import io.ktor.server.plugins.bodylimit.RequestBodyLimit
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.ratelimit.RateLimit
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import org.jetbrains.exposed.v1.jdbc.Database

private const val SERVER_PORT = 8080
private const val MAX_REQUEST_BODY_BYTES = 16_384L

fun main() {
    val databaseSettings = DatabaseSettings.fromEnvironment()
    // "0.0.0.0" makes the server reachable from phones on the same network, not only from this computer.
    embeddedServer(Netty, port = SERVER_PORT, host = "0.0.0.0") { module(databaseSettings) }
        .start(wait = true)
}

fun Application.module(databaseSettings: DatabaseSettings) {
    val database = startDatabase(databaseSettings)
    val houseRepository = HouseRepository(database)
    val houseMembership = HouseMembership(houseRepository)

    installPlugins()

    routing {
        get("/health") {
            call.respondText("OK")
        }
        houseRoutes(houseMembership)
    }
}

private fun Application.startDatabase(databaseSettings: DatabaseSettings): Database {
    val dataSource = connectToDatabase(databaseSettings)
    migrateDatabase(dataSource)
    monitor.subscribe(ApplicationStopped) {
        dataSource.close()
    }
    return Database.connect(dataSource)
}

private fun Application.installPlugins() {
    install(ContentNegotiation) {
        json()
    }
    install(RequestBodyLimit) {
        bodyLimit { MAX_REQUEST_BODY_BYTES }
    }
    install(RateLimit) {
        registerHouseRateLimits()
    }
    install(StatusPages) {
        exception<BadRequestException> { call, _ ->
            val response = ErrorResponse(ErrorCode.INVALID_REQUEST, "The request body is not valid.")
            call.respond(HttpStatusCode.BadRequest, response)
        }
        exception<PayloadTooLargeException> { call, _ ->
            val response = ErrorResponse(ErrorCode.REQUEST_TOO_LARGE, "The request body is too large.")
            call.respond(HttpStatusCode.PayloadTooLarge, response)
        }
        status(HttpStatusCode.TooManyRequests) { call, status ->
            val response = ErrorResponse(ErrorCode.TOO_MANY_REQUESTS, "Too many attempts. Try again later.")
            call.respond(status, response)
        }
    }
}
