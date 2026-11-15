package com.fridgeboard.server.database

import org.jetbrains.exposed.v1.core.Table

object HouseTable : Table("house") {
    val id = uuid("id")
    val name = text("name")
    val inviteCode = text("invite_code")

    override val primaryKey = PrimaryKey(id)
}

object MemberTable : Table("member") {
    val id = uuid("id")
    val houseId = uuid("house_id")
    val displayName = text("display_name")
    val tokenHash = text("token_hash")

    override val primaryKey = PrimaryKey(id)
}
