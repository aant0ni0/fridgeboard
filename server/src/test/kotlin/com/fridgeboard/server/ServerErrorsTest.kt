package com.fridgeboard.server

import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import com.fridgeboard.shared.protocol.ErrorCode
import com.fridgeboard.shared.protocol.ErrorResponse
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.slf4j.Logger.ROOT_LOGGER_NAME
import org.slf4j.LoggerFactory

private const val SECRET_DETAIL = "database password is hunter2"

class ServerErrorsTest {
    private val rootLogger = LoggerFactory.getLogger(ROOT_LOGGER_NAME) as Logger
    private val logEvents = ListAppender<ILoggingEvent>()

    @BeforeTest
    fun startCollectingLogs() {
        logEvents.start()
        rootLogger.addAppender(logEvents)
    }

    @AfterTest
    fun stopCollectingLogs() {
        rootLogger.detachAppender(logEvents)
    }

    @Test
    fun `unexpected error returns 500 without its details`() = testApplication {
        startServerWithFailingRoute()
        val client = createClient {
            install(ContentNegotiation) {
                json()
            }
        }

        val response = client.get("/failing")

        assertEquals(HttpStatusCode.InternalServerError, response.status)
        assertEquals(ErrorCode.INTERNAL_ERROR, response.body<ErrorResponse>().error)
        assertFalse(SECRET_DETAIL in response.bodyAsText())
    }

    @Test
    fun `failed request shows up in the log with its error`() = testApplication {
        startServerWithFailingRoute()

        client.get("/failing")

        val messages = logEvents.list.map { event -> event.formattedMessage }
        val errorMessages = logEvents.list.map { event -> event.throwableProxy?.message }
        assertTrue(messages.any { message -> "500 Internal Server Error" in message && "/failing" in message })
        assertTrue(SECRET_DETAIL in errorMessages)
    }

    private fun ApplicationTestBuilder.startServerWithFailingRoute() {
        application {
            module(TestDatabase.settings)
            routing {
                get("/failing") {
                    error(SECRET_DETAIL)
                }
            }
        }
    }
}
