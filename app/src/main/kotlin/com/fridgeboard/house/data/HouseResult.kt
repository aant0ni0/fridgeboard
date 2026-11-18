package com.fridgeboard.house.data

sealed interface HouseResult<out Value> {
    data class Success<Value>(val value: Value) : HouseResult<Value>

    data class Failure(val reason: HouseFailure) : HouseResult<Nothing>
}

enum class HouseFailure {
    INVALID_NAME,
    INVITE_CODE_NOT_FOUND,
    TOO_MANY_ATTEMPTS,
    NO_CONNECTION,
    SERVER_ERROR,
}
