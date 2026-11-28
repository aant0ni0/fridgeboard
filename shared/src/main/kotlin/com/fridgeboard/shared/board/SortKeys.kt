package com.fridgeboard.shared.board

import com.davidarvelo.fractionalindexing.FractionalIndexing

// Sort keys of list items are made by the fractional indexing library from the digits and Latin letters (D20).
private val SORT_KEY_CHARACTERS = ('0'..'9') + ('A'..'Z') + ('a'..'z')

// A key that puts a new item after the last one; null when the list is empty.
fun sortKeyAfter(lastSortKey: String?): String = FractionalIndexing.generateFractionalIndexBetween(lastSortKey, null)

// A key that puts a moved item between two neighbours; null when there is no neighbour on that side.
// The previous key must sort before the next one.
fun sortKeyBetween(previousSortKey: String?, nextSortKey: String?): String =
    FractionalIndexing.generateFractionalIndexBetween(previousSortKey, nextSortKey)

// The library says that a key is wrong only by throwing. A wrong key from a modified app would make the phones
// fail when they put an item next to it, so the board rules refuse it (D53).
fun isValidSortKey(sortKey: String): Boolean {
    if (sortKey.length > BoardRules.MAX_SORT_KEY_LENGTH) return false
    if (!sortKey.all { character -> character in SORT_KEY_CHARACTERS }) return false
    return try {
        FractionalIndexing.generateFractionalIndexBetween(sortKey, null)
        true
    } catch (exception: Exception) {
        false
    }
}
