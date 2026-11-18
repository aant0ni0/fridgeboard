package com.fridgeboard.house.data

import kotlinx.serialization.Serializable

@Serializable
data class Membership(
    val houseId: String,
    val memberId: String,
    val inviteCode: String,
    val token: String,
) {
    override fun toString(): String = "Membership(houseId=$houseId, memberId=$memberId, inviteCode=$inviteCode)"
}
