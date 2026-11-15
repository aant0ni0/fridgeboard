package com.fridgeboard.server.house.service

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.HexFormat

private const val TOKEN_BYTE_COUNT = 32
private const val INVITE_CODE_LENGTH = 8
private const val INVITE_CODE_ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"

private val secureRandom = SecureRandom()

fun newDeviceToken(): String {
    val tokenBytes = ByteArray(TOKEN_BYTE_COUNT)
    secureRandom.nextBytes(tokenBytes)
    return Base64.getUrlEncoder().withoutPadding().encodeToString(tokenBytes)
}

fun hashToken(token: String): String {
    val sha256 = MessageDigest.getInstance("SHA-256")
    val hashBytes = sha256.digest(token.toByteArray())
    return HexFormat.of().formatHex(hashBytes)
}

fun newInviteCode(): String {
    val inviteCode = StringBuilder()
    repeat(INVITE_CODE_LENGTH) {
        val characterIndex = secureRandom.nextInt(INVITE_CODE_ALPHABET.length)
        inviteCode.append(INVITE_CODE_ALPHABET[characterIndex])
    }
    return inviteCode.toString()
}

fun cleanInviteCode(enteredCode: String): String {
    val upperCaseCode = enteredCode.uppercase()
    return upperCaseCode.filter { character -> character.isLetterOrDigit() }
}
