package com.fridgeboard.house.data

import kotlinx.serialization.Serializable

@Serializable
data class Membership(
    val houseId: String,
    val memberId: String,
    val inviteCode: String,
    val token: String,
    // Missing on phones that joined before the server sent it (D70).
    val houseName: String? = null,
) {
    override fun toString(): String = "Membership(houseId=$houseId, memberId=$memberId, inviteCode=$inviteCode)"
}
