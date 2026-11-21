package com.fridgeboard.di

import android.content.Context
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import com.fridgeboard.board.data.BOARD_DATABASE_NAME
import com.fridgeboard.board.data.BoardDao
import com.fridgeboard.board.data.BoardDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideBoardDatabase(@ApplicationContext context: Context): BoardDatabase =
        Room.databaseBuilder<BoardDatabase>(context, BOARD_DATABASE_NAME)
            .setDriver(AndroidSQLiteDriver())
            .fallbackToDestructiveMigration(dropAllTables = true)
            .build()

    @Provides
    fun provideBoardDao(boardDatabase: BoardDatabase): BoardDao = boardDatabase.boardDao()
}
