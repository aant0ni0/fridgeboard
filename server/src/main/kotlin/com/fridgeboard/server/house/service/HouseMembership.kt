package com.fridgeboard.server.house.service

import com.fridgeboard.server.house.data.HouseRepository
import com.fridgeboard.server.house.data.Member
import com.fridgeboard.server.house.data.NewMember
import kotlin.uuid.Uuid

private const val MAX_NAME_LENGTH = 40
private const val NULL_CHARACTER = '\u0000'

data class Membership(
    val houseId: String,
    val houseName: String,
    val memberId: String,
    val inviteCode: String,
    val token: String,
) {
    override fun toString(): String = "Membership(houseId=$houseId, memberId=$memberId, inviteCode=$inviteCode)"
}

sealed interface MembershipResult {
    data class Joined(val membership: Membership) : MembershipResult

    sealed interface Failure : MembershipResult

    data object InvalidName : Failure

    data object InviteCodeNotFound : Failure
}

class HouseMembership(private val houseRepository: HouseRepository) {
    suspend fun createHouse(houseName: String, displayName: String): MembershipResult {
        val cleanHouseName = cleanName(houseName) ?: return MembershipResult.InvalidName
        val cleanDisplayName = cleanName(displayName) ?: return MembershipResult.InvalidName

        val houseId = Uuid.random().toString()
        val inviteCode = unusedInviteCode()
        val token = newDeviceToken()
        val firstMember = newMember(houseId, cleanDisplayName, token)
        houseRepository.createHouse(houseId, cleanHouseName, inviteCode, firstMember)

        val membership = Membership(
            houseId = houseId,
            houseName = cleanHouseName,
            memberId = firstMember.id,
            inviteCode = inviteCode,
            token = token,
        )
        return MembershipResult.Joined(membership)
    }

    suspend fun joinHouse(inviteCode: String, displayName: String): MembershipResult {
        val cleanDisplayName = cleanName(displayName) ?: return MembershipResult.InvalidName
        val cleanCode = cleanInviteCode(inviteCode)
        val house = houseRepository.findHouseByInviteCode(cleanCode) ?: return MembershipResult.InviteCodeNotFound

        val token = newDeviceToken()
        val member = newMember(house.id, cleanDisplayName, token)
        houseRepository.addMember(member)

        val membership = Membership(
            houseId = house.id,
            houseName = house.name,
            memberId = member.id,
            inviteCode = cleanCode,
            token = token,
        )
        return MembershipResult.Joined(membership)
    }

    // The token is stored only in the member row, so deleting the row also revokes the token (D58).
    suspend fun leaveHouse(member: Member) {
        houseRepository.deleteMember(member.id)
    }

    suspend fun findMemberByToken(token: String): Member? {
        val tokenHash = hashToken(token)
        return houseRepository.findMemberByTokenHash(tokenHash)
    }

    private suspend fun unusedInviteCode(): String {
        while (true) {
            val inviteCode = newInviteCode()
            val isTaken = houseRepository.isInviteCodeTaken(inviteCode)
            if (!isTaken) return inviteCode
        }
    }

    private fun newMember(houseId: String, displayName: String, token: String): NewMember = NewMember(
        id = Uuid.random().toString(),
        houseId = houseId,
        displayName = displayName,
        tokenHash = hashToken(token),
    )

    private fun cleanName(name: String): String? {
        val trimmedName = name.trim()
        if (trimmedName.length !in 1..MAX_NAME_LENGTH) return null
        if (NULL_CHARACTER in trimmedName) return null
        return trimmedName
    }
}
