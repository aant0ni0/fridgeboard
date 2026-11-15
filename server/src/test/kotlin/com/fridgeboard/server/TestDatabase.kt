package com.fridgeboard.server

import com.fridgeboard.server.database.DatabaseSettings
import com.fridgeboard.server.database.connectToDatabase
import com.fridgeboard.server.database.migrateDatabase
import org.jetbrains.exposed.v1.jdbc.Database
import org.testcontainers.postgresql.PostgreSQLContainer

object TestDatabase {
    private val container = PostgreSQLContainer("postgres:18").also { container -> container.start() }

    val settings = DatabaseSettings(url = container.jdbcUrl, user = container.username, password = container.password)

    val migratedDatabase: Database by lazy {
        val dataSource = connectToDatabase(settings)
        migrateDatabase(dataSource)
        Database.connect(dataSource)
    }
}
