package com.fridgeboard.shared.protocol

import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

object SyncTimings {
    val SERVER_PING_PERIOD = 15.seconds
    val SERVER_PING_TIMEOUT = 15.seconds
    val CLIENT_PING_INTERVAL = 15.seconds
    val RECONNECT_FIRST_DELAY = 500.milliseconds
    val RECONNECT_MAX_DELAY = 10.seconds
    const val RECONNECT_JITTER = 0.2
    val STABLE_CONNECTION_TIME = 10.seconds
    val BACKGROUND_DISCONNECT_DELAY = 5.seconds
    val SNAPSHOT_SAVE_DELAY = 1.seconds
    val LOCK_LIFETIME = 15.seconds
    val LOCK_RENEW_INTERVAL = 5.seconds
    val LOCK_EXPIRY_CHECK_INTERVAL = 1.seconds

    // How often a dragged card or a stroke being drawn is sent to the others.
    val LIVE_UPDATE_INTERVAL = 50.milliseconds
    val TEXT_SAVE_DELAY = 500.milliseconds
}
