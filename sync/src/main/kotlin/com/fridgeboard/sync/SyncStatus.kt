package com.fridgeboard.sync

data class SyncStatus(val lastSequenceNumber: Long = 0, val pendingMutationCount: Int = 0)
