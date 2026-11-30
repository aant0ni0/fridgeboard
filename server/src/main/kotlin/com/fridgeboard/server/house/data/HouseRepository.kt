package com.fridgeboard.server.house.data

import com.fridgeboard.server.database.BoardTable
import com.fridgeboard.server.database.HouseTable
import com.fridgeboard.server.database.MemberTable
import com.fridgeboard.server.database.inTransaction
import kotlin.uuid.Uuid
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll

private const val MAIN_BOARD_KIND = "main"

data class NewMember(
    val id: String,
    val houseId: String,
    val displayName: String,
    val tokenHash: String,
)

data class Member(
    val id: String,
    val houseId: String,
    val displayName: String,
)

data class House(val id: String, val name: String)

class HouseRepository(private val database: Database) {
    suspend fun createHouse(houseId: String, houseName: String, inviteCode: String, firstMember: NewMember) {
        database.inTransaction {
            insertHouse(houseId, houseName, inviteCode)
            insertMainBoard(houseId)
            insertMember(firstMember)
        }
    }

    suspend fun addMember(member: NewMember) {
        database.inTransaction {
            insertMember(member)
        }
    }

    suspend fun findHouseByInviteCode(inviteCode: String): House? = database.inTransaction {
        val row = HouseTable
            .selectAll()
            .where { HouseTable.inviteCode eq inviteCode }
            .singleOrNull()
        row?.toHouse()
    }

    suspend fun isInviteCodeTaken(inviteCode: String): Boolean {
        val house = findHouseByInviteCode(inviteCode)
        return house != null
    }

    suspend fun findMemberByTokenHash(tokenHash: String): Member? = database.inTransaction {
        val row = MemberTable
            .selectAll()
            .where { MemberTable.tokenHash eq tokenHash }
            .singleOrNull()
        row?.toMember()
    }

    suspend fun deleteMember(memberId: String) {
        database.inTransaction {
            MemberTable.deleteWhere { MemberTable.id eq Uuid.parse(memberId) }
        }
    }

    private fun insertHouse(houseId: String, houseName: String, inviteCode: String) {
        HouseTable.insert { row ->
            row[HouseTable.id] = Uuid.parse(houseId)
            row[HouseTable.name] = houseName
            row[HouseTable.inviteCode] = inviteCode
        }
    }

    private fun insertMainBoard(houseId: String) {
        BoardTable.insert { row ->
            row[BoardTable.id] = Uuid.random()
            row[BoardTable.houseId] = Uuid.parse(houseId)
            row[BoardTable.kind] = MAIN_BOARD_KIND
        }
    }

    private fun insertMember(member: NewMember) {
        MemberTable.insert { row ->
            row[MemberTable.id] = Uuid.parse(member.id)
            row[MemberTable.houseId] = Uuid.parse(member.houseId)
            row[MemberTable.displayName] = member.displayName
            row[MemberTable.tokenHash] = member.tokenHash
        }
    }

    private fun ResultRow.toHouse(): House = House(
        id = this[HouseTable.id].toString(),
        name = this[HouseTable.name],
    )

    private fun ResultRow.toMember(): Member = Member(
        id = this[MemberTable.id].toString(),
        houseId = this[MemberTable.houseId].toString(),
        displayName = this[MemberTable.displayName],
    )
}
