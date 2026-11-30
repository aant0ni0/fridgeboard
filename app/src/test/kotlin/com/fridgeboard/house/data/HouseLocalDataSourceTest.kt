package com.fridgeboard.house.data

import androidx.datastore.core.CorruptionException
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir

class HouseLocalDataSourceTest {
    @TempDir
    lateinit var folder: File

    private val membership = Membership(houseId = "house", memberId = "anna", inviteCode = "ABCD2345", token = "secret")

    @Test
    fun `new phone has no membership`() = runTest {
        val dataSource = dataSourceIn(membershipFile())

        assertNull(dataSource.membership.first())
    }

    @Test
    fun `saved membership is read back`() = runTest {
        val dataSource = dataSourceIn(membershipFile())

        dataSource.saveMembership(membership)

        assertEquals(membership, dataSource.membership.first())
    }

    @Test
    fun `membership saved before the house name was sent is still read`() = runTest {
        val savedBeforeHouseNames = """{"houseId":"house","memberId":"anna","inviteCode":"ABCD2345","token":"secret"}"""

        val readMembership = MembershipSerializer.readFrom(savedBeforeHouseNames.byteInputStream())

        assertEquals(membership.copy(houseName = null), readMembership)
    }

    @Test
    fun `file that cannot be read is reported as corrupted`() = runTest {
        val unreadableFile = "not a membership".byteInputStream()

        assertFailsWith<CorruptionException> {
            MembershipSerializer.readFrom(unreadableFile)
        }
    }

    @Test
    fun `membership text never shows the token`() {
        assertFalse(membership.token in membership.toString())
    }

    private fun membershipFile(): File = File(folder, MEMBERSHIP_FILE_NAME)

    private fun TestScope.dataSourceIn(file: File): HouseLocalDataSource {
        val dataStore = createMembershipDataStore(MembershipSerializer, file, backgroundScope.coroutineContext)
        return HouseLocalDataSource(dataStore)
    }
}
