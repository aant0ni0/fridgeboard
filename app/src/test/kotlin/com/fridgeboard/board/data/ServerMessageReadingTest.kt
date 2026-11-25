package com.fridgeboard.board.data

import com.fridgeboard.shared.protocol.ServerMessage
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlinx.serialization.SerializationException

class ServerMessageReadingTest {
    @Test
    fun `known message is read`() {
        val message = readServerMessage("""{"type":"lock.changed","cardId":"milk","holderMemberId":null}""")

        assertIs<ServerMessage.LockChanged>(message)
    }

    @Test
    fun `kind of message this version does not know is skipped`() {
        assertNull(readServerMessage("""{"type":"sticker.progress","cardId":"milk"}"""))
    }

    @Test
    fun `known kind of message that cannot be read ends the connection`() {
        val changeOfUnknownKind = """{"type":"op","seq":5,"clientId":"a","mutationId":1,"op":{"type":"item.add"}}"""

        assertFailsWith<SerializationException> { readServerMessage(changeOfUnknownKind) }
    }
}
