package com.fridgeboard.board.data

import androidx.room3.Database
import androidx.room3.RoomDatabase

const val BOARD_DATABASE_NAME = "board.db"

// The saved board is only a copy of the server's board: a new version drops it and the server sends it again
@Database(entities = [CardSnapshotEntity::class, SyncMetaEntity::class], version = 2, exportSchema = false)
abstract class BoardDatabase : RoomDatabase() {
    abstract fun boardDao(): BoardDao
}
