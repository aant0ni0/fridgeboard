package com.fridgeboard.sync

import com.fridgeboard.shared.protocol.SyncTimings
import kotlin.random.Random
import kotlin.time.Duration

class ReconnectBackoff(private val random: Random = Random.Default) {
    private var nextBaseDelay = SyncTimings.RECONNECT_FIRST_DELAY

    fun nextDelay(): Duration {
        val baseDelay = nextBaseDelay
        nextBaseDelay = minOf(baseDelay * 2, SyncTimings.RECONNECT_MAX_DELAY)

        val jitter = random.nextDouble(-SyncTimings.RECONNECT_JITTER, SyncTimings.RECONNECT_JITTER)
        val delayWithJitter = baseDelay * (1 + jitter)
        return minOf(delayWithJitter, SyncTimings.RECONNECT_MAX_DELAY)
    }

    fun reset() {
        nextBaseDelay = SyncTimings.RECONNECT_FIRST_DELAY
    }
}
