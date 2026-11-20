package com.fridgeboard.shared.protocol

import kotlin.time.Duration.Companion.seconds

object SyncTimings {
    val SERVER_PING_PERIOD = 15.seconds
    val SERVER_PING_TIMEOUT = 15.seconds
    val CLIENT_PING_INTERVAL = 15.seconds
}
