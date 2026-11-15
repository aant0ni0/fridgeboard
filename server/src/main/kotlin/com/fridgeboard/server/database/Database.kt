package com.fridgeboard.server.database

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import org.flywaydb.core.Flyway

data class DatabaseSettings(
    val url: String,
    val user: String,
    val password: String,
) {
    companion object {
        fun fromEnvironment(): DatabaseSettings = DatabaseSettings(
            url = requiredEnvironmentVariable("DATABASE_URL"),
            user = requiredEnvironmentVariable("DATABASE_USER"),
            password = requiredEnvironmentVariable("DATABASE_PASSWORD"),
        )
    }
}

fun connectToDatabase(settings: DatabaseSettings): HikariDataSource {
    val config = HikariConfig()
    config.jdbcUrl = settings.url
    config.username = settings.user
    config.password = settings.password
    return HikariDataSource(config)
}

fun migrateDatabase(dataSource: HikariDataSource) {
    val flyway = Flyway.configure().dataSource(dataSource).load()
    flyway.migrate()
}

private fun requiredEnvironmentVariable(name: String): String =
    System.getenv(name) ?: error("Environment variable $name is not set")
