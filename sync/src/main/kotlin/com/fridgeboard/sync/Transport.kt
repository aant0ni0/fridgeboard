package com.fridgeboard.sync

import com.fridgeboard.shared.protocol.ClientMessage

interface Transport {
    fun send(message: ClientMessage)
}
