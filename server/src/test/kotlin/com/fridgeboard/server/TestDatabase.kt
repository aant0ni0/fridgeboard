package com.fridgeboard.server

import com.fridgeboard.server.database.DatabaseSettings
import org.testcontainers.postgresql.PostgreSQLContainer

object TestDatabase {
    private val container = PostgreSQLContainer("postgres:18").also { container -> container.start() }

    val settings = DatabaseSettings(url = container.jdbcUrl, user = container.username, password = container.password)
}
