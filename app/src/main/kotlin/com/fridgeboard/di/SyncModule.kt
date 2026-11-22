package com.fridgeboard.di

import com.fridgeboard.board.data.WebSocketTransport
import com.fridgeboard.sync.SyncEngine
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import java.util.UUID
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object SyncModule {
    // A new clientId for every launch of the app (D40).
    @Provides
    @Singleton
    fun provideSyncEngine(webSocketTransport: WebSocketTransport): SyncEngine =
        SyncEngine(clientId = UUID.randomUUID().toString(), transport = webSocketTransport)
}
