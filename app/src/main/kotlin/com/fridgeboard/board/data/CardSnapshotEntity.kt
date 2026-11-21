package com.fridgeboard.board.data

import androidx.room3.Entity
import androidx.room3.PrimaryKey

@Entity(tableName = "card_snapshot")
data class CardSnapshotEntity(@PrimaryKey val cardId: String, val json: String)
