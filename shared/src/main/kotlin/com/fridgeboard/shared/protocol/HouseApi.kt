package com.fridgeboard.shared.protocol

import kotlinx.serialization.Serializable

@Serializable
data class CreateHouseRequest(val houseName: String, val displayName: String)

@Serializable
data class CreateHouseResponse(
    val houseId: String,
    val houseName: String,
    val memberId: String,
    val inviteCode: String,
    val token: String,
)

@Serializable
data class JoinHouseRequest(val inviteCode: String, val displayName: String)

@Serializable
data class JoinHouseResponse(
    val houseId: String,
    val houseName: String,
    val memberId: String,
    val inviteCode: String,
    val token: String,
)

@Serializable
data class ErrorResponse(val error: ErrorCode, val message: String)

@Serializable
enum class ErrorCode {
    INVALID_REQUEST,
    INVITE_CODE_NOT_FOUND,
    TOO_MANY_REQUESTS,
    REQUEST_TOO_LARGE,
    INTERNAL_ERROR,
}
