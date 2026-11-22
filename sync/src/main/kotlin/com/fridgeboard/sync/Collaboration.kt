package com.fridgeboard.sync

import com.fridgeboard.shared.protocol.OnlineMember

data class Collaboration(
    val onlineMembers: List<OnlineMember> = emptyList(),
    val lockHolderByCardId: Map<String, String> = emptyMap(),
) {
    // A card held by this member gets no name, because the person already knows they are using it.
    fun cardUserNamesSeenBy(memberId: String?): Map<String, String> {
        val nameByMemberId = onlineMembers.associate { member -> member.memberId to member.displayName }
        val cardUserNames = mutableMapOf<String, String>()
        for ((cardId, holderMemberId) in lockHolderByCardId) {
            if (holderMemberId == memberId) continue

            val holderName = nameByMemberId[holderMemberId] ?: continue
            cardUserNames[cardId] = holderName
        }
        return cardUserNames
    }
}
