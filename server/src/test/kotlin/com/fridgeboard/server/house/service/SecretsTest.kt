package com.fridgeboard.server.house.service

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class SecretsTest {
    @Test
    fun `every device token is new and 32 bytes long`() {
        val firstToken = newDeviceToken()
        val secondToken = newDeviceToken()

        assertEquals(43, firstToken.length)
        assertNotEquals(firstToken, secondToken)
    }

    @Test
    fun `token hash is the same for the same token and does not reveal it`() {
        val token = newDeviceToken()

        val hash = hashToken(token)

        assertEquals(64, hash.length)
        assertEquals(hash, hashToken(token))
        assertNotEquals(token, hash)
    }

    @Test
    fun `invite code has 8 characters without look-alike ones`() {
        repeat(100) {
            val inviteCode = newInviteCode()

            assertEquals(8, inviteCode.length)
            assertTrue(inviteCode.none { character -> character in "0O1IL" }, inviteCode)
        }
    }

    @Test
    fun `entered invite code is cleaned from lower case, spaces and dashes`() {
        val cleanCode = cleanInviteCode(" k7q2 xm-pa ")

        assertEquals("K7Q2XMPA", cleanCode)
    }
}
