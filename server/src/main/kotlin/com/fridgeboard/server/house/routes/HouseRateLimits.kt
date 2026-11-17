package com.fridgeboard.server.house.routes

import io.ktor.server.application.ApplicationCall
import io.ktor.server.plugins.origin
import io.ktor.server.plugins.ratelimit.RateLimitConfig
import io.ktor.server.plugins.ratelimit.RateLimitName
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

val CREATE_HOUSE_RATE_LIMIT = RateLimitName("create-house")
val JOIN_HOUSE_RATE_LIMIT = RateLimitName("join-house")

fun RateLimitConfig.registerHouseRateLimits() {
    register(CREATE_HOUSE_RATE_LIMIT) {
        rateLimiter(limit = 10, refillPeriod = 1.hours)
        requestKey { call -> clientAddress(call) }
    }
    register(JOIN_HOUSE_RATE_LIMIT) {
        rateLimiter(limit = 5, refillPeriod = 1.minutes)
        requestKey { call -> clientAddress(call) }
    }
}

private fun clientAddress(call: ApplicationCall): String = call.request.origin.remoteHost
