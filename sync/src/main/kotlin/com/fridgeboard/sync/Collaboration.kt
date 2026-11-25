package com.fridgeboard.sync

import com.fridgeboard.shared.protocol.OnlineMember

data class Collaboration(
    val onlineMembers: List<OnlineMember> = emptyList(),
    // A drawing card may be held by several people at once (D48).
    val lockHoldersByCardId: Map<String, List<String>> = emptyMap(),
) {
    // The names of the people using each card. This member is left out, because the person already knows.
    fun cardUserNamesSeenBy(memberId: String?): Map<String, List<String>> {
        val nameByMemberId = onlineMembers.associate { member -> member.memberId to member.displayName }
        val cardUserNames = mutableMapOf<String, List<String>>()
        for ((cardId, holderMemberIds) in lockHoldersByCardId) {
            val otherHolderIds = holderMemberIds.filter { holderMemberId -> holderMemberId != memberId }
            val otherHolderNames = otherHolderIds.mapNotNull { holderMemberId -> nameByMemberId[holderMemberId] }
            if (otherHolderNames.isNotEmpty()) {
                cardUserNames[cardId] = otherHolderNames
            }
        }
        return cardUserNames
    }
}
