package com.fridgeboard.board.data

import androidx.room3.Entity
import androidx.room3.PrimaryKey

@Entity(tableName = "sync_meta")
data class SyncMetaEntity(
    @PrimaryKey val id: Int = 0,
    val houseId: String,
    val lastSequenceNumber: Long,
)
