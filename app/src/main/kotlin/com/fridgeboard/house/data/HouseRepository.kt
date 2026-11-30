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

        val membership = Membership(
            houseId = createdHouse.houseId,
            memberId = createdHouse.memberId,
            inviteCode = createdHouse.inviteCode,
            token = createdHouse.token,
            houseName = createdHouse.houseName,
        )
        return rememberMembership(membership)
    }

    suspend fun joinHouse(inviteCode: String, displayName: String): HouseResult<Membership> {
        val result = houseRemoteDataSource.joinHouse(inviteCode, displayName)
        val joinedHouse = when (result) {
            is HouseResult.Success -> result.value
            is HouseResult.Failure -> return result
        }

        val membership = Membership(
            houseId = joinedHouse.houseId,
            memberId = joinedHouse.memberId,
            inviteCode = joinedHouse.inviteCode,
            token = joinedHouse.token,
            houseName = joinedHouse.houseName,
        )
        return rememberMembership(membership)
    }

    // The server revokes the token first, so the phone forgets it only once it no longer works (D58).
    suspend fun leaveHouse(): HouseResult<Unit> {
        val currentMembership = membership.first() ?: return HouseResult.Success(Unit)
        val result = houseRemoteDataSource.leaveHouse(currentMembership.token)
        if (result is HouseResult.Failure) return result

        houseLocalDataSource.clearMembership()
        return result
    }

    private suspend fun rememberMembership(membership: Membership): HouseResult<Membership> {
        houseLocalDataSource.saveMembership(membership)
        return HouseResult.Success(membership)
    }
}
