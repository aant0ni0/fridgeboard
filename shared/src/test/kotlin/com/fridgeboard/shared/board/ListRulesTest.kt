package com.fridgeboard.shared.board

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ListRulesTest {
    @Test
    fun `items are kept in the order of their sort keys`() {
        val firstKey = sortKeyAfter(null)
        val secondKey = sortKeyAfter(firstKey)
        val withSecond = BoardRules.applyOperation(boardWithList(), addItem("bread", sortKey = secondKey), 2)

        val withBoth = BoardRules.applyOperation(withSecond, addItem("milk", sortKey = firstKey), 3)

        assertEquals(listOf("milk", "bread"), withBoth.cards.single().items.map { item -> item.id })
    }

    @Test
    fun `two items with the same sort key are put in the order of their ids`() {
        val sameKey = sortKeyAfter(null)
        val withB = BoardRules.applyOperation(boardWithList(), addItem("b", sortKey = sameKey), 2)

        val withBoth = BoardRules.applyOperation(withB, addItem("a", sortKey = sameKey), 3)

        assertEquals(listOf("a", "b"), withBoth.cards.single().items.map { item -> item.id })
    }

    @Test
    fun `item text is changed, checked and deleted`() {
        val withMilk = BoardRules.applyOperation(boardWithList(), addItem("milk"), 2)

        val renamed = BoardRules.applyOperation(withMilk, BoardOperation.SetListItemText("list", "milk", "oat milk"), 3)
        val checked = BoardRules.applyOperation(renamed, BoardOperation.CheckListItem("list", "milk", true), 4)
        val deleted = BoardRules.applyOperation(checked, BoardOperation.DeleteListItem("list", "milk"), 5)

        assertEquals(
            ListItem("milk", "oat milk", checked = true, sortKey = sortKeyAfter(null)),
            checked.items().single(),
        )
        assertEquals(emptyList(), deleted.items())
    }

    @Test
    fun `moved item is put between its new neighbours`() {
        val firstKey = sortKeyAfter(null)
        val secondKey = sortKeyAfter(firstKey)
        val thirdKey = sortKeyAfter(secondKey)
        val withMilk = BoardRules.applyOperation(boardWithList(), addItem("milk", sortKey = firstKey), 2)
        val withBread = BoardRules.applyOperation(withMilk, addItem("bread", sortKey = secondKey), 3)
        val withEggs = BoardRules.applyOperation(withBread, addItem("eggs", sortKey = thirdKey), 4)
        val moveEggs = BoardOperation.MoveListItem("list", "eggs", sortKeyBetween(firstKey, secondKey))

        val moved = BoardRules.applyOperation(withEggs, moveEggs, 5)

        assertNull(BoardRules.validate(withEggs, moveEggs))
        assertEquals(listOf("milk", "eggs", "bread"), moved.items().map { item -> item.id })
    }

    @Test
    fun `move with a wrong sort key is refused`() {
        val board = BoardRules.applyOperation(boardWithList(), addItem("milk"), 2)

        val wrongMove = BoardOperation.MoveListItem("list", "milk", "zz")

        assertEquals(RejectionReason.INVALID, BoardRules.validate(board, wrongMove))
    }

    @Test
    fun `change to an item that is already gone is accepted and changes nothing`() {
        val board = boardWithList()
        val changes = listOf(
            BoardOperation.SetListItemText("list", "gone", "bread"),
            BoardOperation.CheckListItem("list", "gone", true),
            BoardOperation.MoveListItem("list", "gone", sortKeyAfter(null)),
            BoardOperation.DeleteListItem("list", "gone"),
        )

        for (change in changes) {
            assertNull(BoardRules.validate(board, change))
            assertEquals(board, BoardRules.applyOperation(board, change, sequenceNumber = 2))
        }
    }

    @Test
    fun `list title is set`() {
        val withTitle = BoardRules.applyOperation(boardWithList(), BoardOperation.SetCardTitle("list", "Shopping"), 2)

        assertEquals("Shopping", withTitle.cards.single().title)
    }

    @Test
    fun `list changes on a text card or a missing card are refused`() {
        val board = BoardRules.applyOperation(BoardState(), addCard("note", CardType.TEXT), sequenceNumber = 1)

        assertEquals(RejectionReason.INVALID, BoardRules.validate(board, addItem("milk", cardId = "note")))
        assertEquals(RejectionReason.INVALID, BoardRules.validate(board, BoardOperation.SetCardTitle("note", "Hi")))
        assertEquals(RejectionReason.NOT_FOUND, BoardRules.validate(board, addItem("milk", cardId = "missing")))
    }

    @Test
    fun `texts over their limits are refused`() {
        val board = BoardRules.applyOperation(boardWithList(), addItem("milk"), 2)
        val longItem = "a".repeat(BoardRules.MAX_LIST_ITEM_LENGTH + 1)
        val longTitle = "a".repeat(BoardRules.MAX_LIST_TITLE_LENGTH + 1)

        assertEquals(RejectionReason.INVALID, BoardRules.validate(board, addItem("bread", text = longItem)))
        assertEquals(
            RejectionReason.INVALID,
            BoardRules.validate(board, BoardOperation.SetListItemText("list", "milk", longItem)),
        )
        assertEquals(
            RejectionReason.INVALID,
            BoardRules.validate(board, BoardOperation.SetCardTitle("list", longTitle)),
        )
    }

    @Test
    fun `item over the limit of a list is refused`() {
        var board = boardWithList()
        var lastSortKey: String? = null
        repeat(BoardRules.MAX_LIST_ITEMS) { itemNumber ->
            val sortKey = sortKeyAfter(lastSortKey)
            board = BoardRules.applyOperation(board, addItem("item-$itemNumber", sortKey = sortKey), itemNumber + 2L)
            lastSortKey = sortKey
        }

        val oneMore = addItem("one-more", sortKey = sortKeyAfter(lastSortKey))

        assertEquals(RejectionReason.INVALID, BoardRules.validate(board, oneMore))
    }

    @Test
    fun `item with an id already on the board or a wrong sort key is refused`() {
        val board = BoardRules.applyOperation(boardWithList(), addItem("milk"), 2)

        assertEquals(RejectionReason.INVALID, BoardRules.validate(board, addItem("milk")))
        assertEquals(RejectionReason.INVALID, BoardRules.validate(board, addItem("bread", sortKey = "")))
        assertEquals(RejectionReason.INVALID, BoardRules.validate(board, addItem("bread", sortKey = "zz")))
    }

    @Test
    fun `sort key after another one sorts after it`() {
        val firstKey = sortKeyAfter(null)
        val secondKey = sortKeyAfter(firstKey)

        assertTrue(firstKey < secondKey)
        assertTrue(isValidSortKey(secondKey))
    }

    @Test
    fun `wrong sort keys are recognized`() {
        assertFalse(isValidSortKey(""))
        assertFalse(isValidSortKey("a0 "))
        // The head "z" promises a long key, so "zz" is too short.
        assertFalse(isValidSortKey("zz"))
        // A key may not end with the smallest digit.
        assertFalse(isValidSortKey("a00"))
    }

    @Test
    fun `sort key longer than the limit is refused`() {
        val longestKey = "a0" + "1".repeat(BoardRules.MAX_SORT_KEY_LENGTH - 2)
        val tooLongKey = "a0" + "1".repeat(BoardRules.MAX_SORT_KEY_LENGTH - 1)

        assertTrue(isValidSortKey(longestKey))
        assertFalse(isValidSortKey(tooLongKey))
    }

    private fun boardWithList(): BoardState =
        BoardRules.applyOperation(BoardState(), addCard("list", CardType.LIST), sequenceNumber = 1)

    private fun BoardState.items(): List<ListItem> = cards.single().items

    private fun addCard(cardId: String, cardType: CardType) = BoardOperation.AddCard(
        cardId = cardId,
        cardType = cardType,
        x = 0f,
        y = 0f,
        color = CardColor.YELLOW,
    )

    private fun addItem(
        itemId: String,
        cardId: String = "list",
        text: String = itemId,
        sortKey: String = sortKeyAfter(null),
    ) = BoardOperation.AddListItem(cardId, itemId, text, sortKey)
}
