package com.fridgeboard.sync

import kotlin.time.Duration

data class SyncStatus(
    val lastSequenceNumber: Long = 0,
    val pendingMutationCount: Int = 0,
    val latency: Duration? = null,
    val isConnected: Boolean = false,
    // False until the phone has any board of the house: a saved one or one from the server (D68).
    val isBoardLoaded: Boolean = false,
)
