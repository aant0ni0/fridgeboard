package com.fridgeboard.server

import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import kotlin.test.Test
import kotlin.test.assertEquals

class HealthTest {
    @Test
    fun `health endpoint returns 200 OK`() = testApplication {
        application { module(TestDatabase.settings) }

        val response = client.get("/health")

        assertEquals(HttpStatusCode.OK, response.status)
    }
}
