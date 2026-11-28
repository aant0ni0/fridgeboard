package com.fridgeboard.house.data

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

@Singleton
class HouseRepository @Inject constructor(
    private val houseRemoteDataSource: HouseRemoteDataSource,
    private val houseLocalDataSource: HouseLocalDataSource,
) {
    val membership: Flow<Membership?> = houseLocalDataSource.membership

    suspend fun createHouse(houseName: String, displayName: String): HouseResult<Membership> {
        val result = houseRemoteDataSource.createHouse(houseName, displayName)
        val createdHouse = when (result) {
            is HouseResult.Success -> result.value
            is HouseResult.Failure -> return result
        }

        return rememberMembership(
            houseId = createdHouse.houseId,
            memberId = createdHouse.memberId,
            inviteCode = createdHouse.inviteCode,
            token = createdHouse.token,
        )
    }

    suspend fun joinHouse(inviteCode: String, displayName: String): HouseResult<Membership> {
        val result = houseRemoteDataSource.joinHouse(inviteCode, displayName)
        val joinedHouse = when (result) {
            is HouseResult.Success -> result.value
            is HouseResult.Failure -> return result
        }

        return rememberMembership(
            houseId = joinedHouse.houseId,
            memberId = joinedHouse.memberId,
            inviteCode = joinedHouse.inviteCode,
            token = joinedHouse.token,
        )
    }

    // The server revokes the token first, so the phone forgets it only once it no longer works (D58).
    suspend fun leaveHouse(): HouseResult<Unit> {
        val currentMembership = membership.first() ?: return HouseResult.Success(Unit)
        val result = houseRemoteDataSource.leaveHouse(currentMembership.token)
        if (result is HouseResult.Failure) return result

        houseLocalDataSource.clearMembership()
        return result
    }

    private suspend fun rememberMembership(
        houseId: String,
        memberId: String,
        inviteCode: String,
        token: String,
    ): HouseResult<Membership> {
        val membership = Membership(houseId, memberId, inviteCode, token)
        houseLocalDataSource.saveMembership(membership)
        return HouseResult.Success(membership)
    }
}
