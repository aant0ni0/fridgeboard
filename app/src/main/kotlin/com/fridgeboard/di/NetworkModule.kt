package com.fridgeboard.di

import com.fridgeboard.BuildConfig
import com.fridgeboard.shared.protocol.SyncTimings
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.serialization.kotlinx.json.DefaultJson
import io.ktor.serialization.kotlinx.json.json
import javax.inject.Singleton
import kotlin.time.toJavaDuration
import kotlinx.serialization.json.Json

// A newer server may add fields to its HTTP answers; this version ignores the ones it does not know (D71).
val ServerAnswerJson = Json(DefaultJson) { ignoreUnknownKeys = true }

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {
    @Provides
    @Singleton
    fun provideHttpClient(): HttpClient = HttpClient(OkHttp) {
        engine {
            config {
                pingInterval(SyncTimings.CLIENT_PING_INTERVAL.toJavaDuration())
            }
        }
        install(ContentNegotiation) {
            json(ServerAnswerJson)
        }
        install(WebSockets)
        defaultRequest {
            url(BuildConfig.SERVER_URL)
        }
    }
}
