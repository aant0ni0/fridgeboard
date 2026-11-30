package com.fridgeboard.server.house.service

import com.fridgeboard.server.TestDatabase
import com.fridgeboard.server.database.BoardTable
import com.fridgeboard.server.database.MemberTable
import com.fridgeboard.server.house.data.HouseRepository
import com.fridgeboard.server.house.data.Member
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.uuid.Uuid
import kotlinx.coroutines.test.runTest
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction

class HouseMembershipTest {
    private val database = TestDatabase.migratedDatabase
    private val houseMembership = HouseMembership(HouseRepository(database))

    @Test
    fun `new house gets a board and its first member`() = runTest {
        val result = houseMembership.createHouse(houseName = "Flat", displayName = "Anna")

        val membership = assertIs<MembershipResult.Joined>(result).membership
        assertEquals(1, countBoards(membership.houseId))
        assertEquals(hashToken(membership.token), savedTokenHash(membership.memberId))
    }

    @Test
    fun `database keeps only the hash of the token`() = runTest {
        val result = houseMembership.createHouse(houseName = "Flat", displayName = "Anna")

        val membership = assertIs<MembershipResult.Joined>(result).membership
        assertNotEquals(membership.token, savedTokenHash(membership.memberId))
    }

    @Test
    fun `membership text never shows the token`() = runTest {
        val result = houseMembership.createHouse(houseName = "Flat", displayName = "Anna")

        val membership = assertIs<MembershipResult.Joined>(result).membership
        assertFalse(membership.token in membership.toString())
    }

    @Test
    fun `member joins with a code typed in lower case and with spaces`() = runTest {
        val createResult = houseMembership.createHouse(houseName = "Flat", displayName = "Anna")
        val annaMembership = assertIs<MembershipResult.Joined>(createResult).membership
        val typedCode = annaMembership.inviteCode.lowercase().chunked(4).joinToString(" ")

        val joinResult = houseMembership.joinHouse(inviteCode = typedCode, displayName = "Ben")

        val benMembership = assertIs<MembershipResult.Joined>(joinResult).membership
        assertEquals(annaMembership.houseId, benMembership.houseId)
        assertEquals("Flat", benMembership.houseName)
        assertNotEquals(annaMembership.token, benMembership.token)
    }

    @Test
    fun `wrong invite code is not found`() = runTest {
        val result = houseMembership.joinHouse(inviteCode = "AAAAAAAA", displayName = "Ben")

        assertEquals(MembershipResult.InviteCodeNotFound, result)
    }

    @Test
    fun `empty, too long or broken names are refused`() = runTest {
        val emptyHouseName = houseMembership.createHouse(houseName = "  ", displayName = "Anna")
        val tooLongHouseName = houseMembership.createHouse(houseName = "a".repeat(41), displayName = "Anna")
        val brokenDisplayName = houseMembership.createHouse(houseName = "Flat", displayName = "An\u0000na")
        val emptyDisplayName = houseMembership.joinHouse(inviteCode = "AAAAAAAA", displayName = "")

        assertEquals(MembershipResult.InvalidName, emptyHouseName)
        assertEquals(MembershipResult.InvalidName, tooLongHouseName)
        assertEquals(MembershipResult.InvalidName, brokenDisplayName)
        assertEquals(MembershipResult.InvalidName, emptyDisplayName)
    }

    @Test
    fun `token finds the member who received it`() = runTest {
        val result = houseMembership.createHouse(houseName = "Flat", displayName = "Anna")
        val membership = assertIs<MembershipResult.Joined>(result).membership

        val member = houseMembership.findMemberByToken(membership.token)

        assertEquals(Member(id = membership.memberId, houseId = membership.houseId, displayName = "Anna"), member)
    }

    @Test
    fun `unknown token finds no member`() = runTest {
        val member = houseMembership.findMemberByToken(newDeviceToken())

        assertNull(member)
    }

    private fun countBoards(houseId: String): Long = transaction(database) {
        BoardTable
            .selectAll()
            .where { BoardTable.houseId eq Uuid.parse(houseId) }
            .count()
    }

    private fun savedTokenHash(memberId: String): String = transaction(database) {
        val row = MemberTable
            .selectAll()
            .where { MemberTable.id eq Uuid.parse(memberId) }
            .single()
        row[MemberTable.tokenHash]
    }
}
