package com.fridgeboard.sync

import kotlin.time.Duration

data class SyncStatus(
    val lastSequenceNumber: Long = 0,
    val pendingMutationCount: Int = 0,
    val latency: Duration? = null,
    val isConnected: Boolean = false,
)
