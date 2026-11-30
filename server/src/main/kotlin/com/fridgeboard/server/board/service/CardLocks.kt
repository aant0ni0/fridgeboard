package com.fridgeboard.server.board.service

import com.fridgeboard.server.house.data.Member
import com.fridgeboard.shared.board.BoardOperation
import com.fridgeboard.shared.protocol.HeldLock
import com.fridgeboard.shared.protocol.LockPurpose
import com.fridgeboard.shared.protocol.SyncTimings
import com.fridgeboard.shared.protocol.requiredLockPurpose
import kotlin.time.TimeMark
import kotlin.time.TimeSource

data class CardLock(
    val cardId: String,
    val clientId: String,
    val holderMemberId: String,
    val holderName: String,
    val purpose: LockPurpose,
    val expiresAt: TimeMark,
) {
    fun isExpired(): Boolean = expiresAt.hasPassedNow()
}

// Who holds which card. It sends nothing itself: HouseRoom tells the phones.
// Not thread-safe on its own; HouseRoom uses it only while holding its mutex (D11, D67).
class CardLocks(private val timeSource: TimeSource) {
    // A text card or a moved card has at most one lock; a drawing card may have one per phone drawing on it (D48).
    private val locks = mutableListOf<CardLock>()

    // Deleting needs no lock of its own, but a card someone else is using cannot be deleted (S4).
    fun blocks(clientId: String, operation: BoardOperation): Boolean {
        val cardId = operation.cardId
        if (operation is BoardOperation.DeleteCard) {
            return lockHeldBySomeoneElse(clientId, cardId) != null
        }

        val requiredPurpose = operation.requiredLockPurpose() ?: return false
        val ownLock = ownLockOn(clientId, cardId)
        return ownLock?.purpose != requiredPurpose
    }

    // A shared lock shares the card only with locks of the same purpose; any other lock needs the card to itself.
    fun lockBlocking(clientId: String, cardId: String, purpose: LockPurpose): CardLock? {
        val locksOfOthers = validLocksOn(cardId).filter { lock -> lock.clientId != clientId }
        if (purpose.isShared) {
            return locksOfOthers.find { lock -> lock.purpose != purpose }
        }
        return locksOfOthers.firstOrNull()
    }

    fun lockHeldBySomeoneElse(clientId: String, cardId: String): CardLock? =
        validLocksOn(cardId).find { lock -> lock.clientId != clientId }

    fun ownLockOn(clientId: String, cardId: String): CardLock? =
        validLocksOn(cardId).find { lock -> lock.clientId == clientId }

    // Replaces any earlier lock of the same phone on this card.
    fun take(clientId: String, member: Member, cardId: String, purpose: LockPurpose) {
        locks.removeAll { lock -> lock.clientId == clientId && lock.cardId == cardId }
        val newLock = CardLock(
            cardId = cardId,
            clientId = clientId,
            holderMemberId = member.id,
            holderName = member.displayName,
            purpose = purpose,
            expiresAt = newExpiryTime(),
        )
        locks.add(newLock)
    }

    fun renew(lock: CardLock) {
        locks.remove(lock)
        locks.add(lock.copy(expiresAt = newExpiryTime()))
    }

    // Each of the functions that remove locks returns the cards whose holders changed.
    fun release(clientId: String, cardId: String): List<String> =
        removeLocksWhere { lock -> lock.clientId == clientId && lock.cardId == cardId }

    fun releaseAllOf(clientId: String): List<String> = removeLocksWhere { lock -> lock.clientId == clientId }

    fun removeExpired(): List<String> = removeLocksWhere { lock -> lock.isExpired() }

    fun holderMemberIdsOn(cardId: String): List<String> =
        validLocksOn(cardId).map { lock -> lock.holderMemberId }.distinct()

    fun heldLocks(): List<HeldLock> {
        val validLocks = locks.filterNot { lock -> lock.isExpired() }
        val lockedCardIds = validLocks.map { lock -> lock.cardId }.distinct()
        return lockedCardIds.map { cardId -> HeldLock(cardId, holderMemberIdsOn(cardId)) }
    }

    private fun validLocksOn(cardId: String): List<CardLock> =
        locks.filter { lock -> lock.cardId == cardId && !lock.isExpired() }

    private fun newExpiryTime(): TimeMark = timeSource.markNow() + SyncTimings.LOCK_LIFETIME

    private fun removeLocksWhere(condition: (CardLock) -> Boolean): List<String> {
        val removedLocks = locks.filter(condition)
        locks.removeAll(removedLocks)
        return removedLocks.map { lock -> lock.cardId }.distinct()
    }
}
