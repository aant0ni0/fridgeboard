package com.fridgeboard.shared.protocol

// Raised, together with the server's oldest supported version, for a change older apps cannot read, such as
// a new field or value in a message they know. A new kind of server message is skipped by them (D71, D72).
const val PROTOCOL_VERSION = 1
