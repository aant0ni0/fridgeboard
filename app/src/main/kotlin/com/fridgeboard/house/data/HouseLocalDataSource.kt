package com.fridgeboard.house.data

import androidx.datastore.core.DataStore
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow

class HouseLocalDataSource @Inject constructor(private val dataStore: DataStore<Membership?>) {
    val membership: Flow<Membership?> = dataStore.data

    suspend fun saveMembership(membership: Membership) {
        dataStore.updateData { membership }
    }

    suspend fun clearMembership() {
        dataStore.updateData { null }
    }
}
