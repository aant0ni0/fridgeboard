package com.fridgeboard.server

import com.fridgeboard.server.board.data.PostgresBoardRepository
import com.fridgeboard.server.board.routes.boardSocketRoutes
import com.fridgeboard.server.board.service.HouseRoomRegistry
import com.fridgeboard.server.database.DatabaseSettings
import com.fridgeboard.server.database.connectToDatabase
import com.fridgeboard.server.database.migrateDatabase
import com.fridgeboard.server.house.data.HouseRepository
import com.fridgeboard.server.house.routes.houseRoutes
import com.fridgeboard.server.house.routes.registerDeviceTokenAuthentication
import com.fridgeboard.server.house.routes.registerHouseRateLimits
import com.fridgeboard.server.house.service.HouseMembership
import com.fridgeboard.shared.protocol.ErrorCode
import com.fridgeboard.shared.protocol.ErrorResponse
import com.fridgeboard.shared.protocol.SyncTimings
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationStopped
import io.ktor.server.application.install
import io.ktor.server.application.log
import io.ktor.server.auth.Authentication
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.plugins.PayloadTooLargeException
import io.ktor.server.plugins.bodylimit.RequestBodyLimit
import io.ktor.server.plugins.calllogging.CallLogging
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.forwardedheaders.XForwardedHeaders
import io.ktor.server.plugins.ratelimit.RateLimit
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.path
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.pingPeriod
import io.ktor.server.websocket.timeout
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.exposed.v1.jdbc.Database

private const val SERVER_PORT = 8080
private const val MAX_MESSAGE_BYTES = 16_384L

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
    val boardRepository = PostgresBoardRepository(database)
    val houseRoomRegistry = HouseRoomRegistry(boardRepository)

    installPlugins()
    installAuthentication(houseMembership)
    launch { removeExpiredLocksForever(houseRoomRegistry) }

    routing {
        get("/health") {
            call.respondText("OK")
        }
        route("/api") {
            install(RequestBodyLimit) {
                bodyLimit { MAX_MESSAGE_BYTES }
            }
            houseRoutes(houseMembership)
        }
        boardSocketRoutes(houseRoomRegistry)
    }
}

private suspend fun removeExpiredLocksForever(houseRoomRegistry: HouseRoomRegistry) {
    while (true) {
        delay(SyncTimings.LOCK_EXPIRY_CHECK_INTERVAL)
        houseRoomRegistry.removeExpiredLocks()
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
    install(CallLogging)
    install(ContentNegotiation) {
        json()
    }
    install(WebSockets) {
        pingPeriod = SyncTimings.SERVER_PING_PERIOD
        timeout = SyncTimings.SERVER_PING_TIMEOUT
        maxFrameSize = MAX_MESSAGE_BYTES
    }
    // Cloud Run passes requests on through Google's proxy and adds the phone's address as the last
    // X-Forwarded-For entry. Earlier entries come from the phone itself and could be made up (D81).
    install(XForwardedHeaders) {
        useLastProxy()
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
        exception<Throwable> { call, cause ->
            call.application.log.error("Unexpected error on ${call.request.path()}", cause)
            val response = ErrorResponse(ErrorCode.INTERNAL_ERROR, "Something went wrong on the server.")
            call.respond(HttpStatusCode.InternalServerError, response)
        }
        status(HttpStatusCode.TooManyRequests) { call, status ->
            val response = ErrorResponse(ErrorCode.TOO_MANY_REQUESTS, "Too many attempts. Try again later.")
            call.respond(status, response)
        }
    }
}

private fun Application.installAuthentication(houseMembership: HouseMembership) {
    install(Authentication) {
        registerDeviceTokenAuthentication(houseMembership)
    }
}
