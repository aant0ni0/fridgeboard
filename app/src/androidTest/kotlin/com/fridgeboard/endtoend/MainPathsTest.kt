package com.fridgeboard.endtoend

import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.UiAutomatorTestScope
import androidx.test.uiautomator.textAsString
import androidx.test.uiautomator.uiAutomator
import com.fridgeboard.BuildConfig
import com.fridgeboard.R
import org.junit.Assert.assertFalse
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith

private const val MEMBER_NAME = "UI tester"
private const val EDIT_TEXT = "android.widget.EditText"
private const val CHECKBOX = "android.widget.CheckBox"

// End-to-end tests of the main paths: the real app on a phone or emulator against the real server.
// They need the server from Docker Compose running at the address the debug build uses (README).
// All tests share one house made at the start, because the server allows only a few new houses per hour.
// Test names are in camelCase: names with spaces need Android 11, and the app still runs on Android 8.
@RunWith(AndroidJUnit4::class)
class MainPathsTest {
    companion object {
        private lateinit var house: TestHouse

        @BeforeClass
        @JvmStatic
        fun createHouse() {
            house = TestHouse.create("UI test ${System.currentTimeMillis()}")
        }
    }

    @Test
    fun joiningWithTheInviteCodeOpensTheBoardOfTheHouse() = uiAutomator {
        startApp(BuildConfig.APPLICATION_ID)
        leaveHouseIfJoined()

        joinTestHouse(house)

        elementWithText(house.name)
        elementDescribedAs(appString(R.string.member_online, MEMBER_NAME))
    }

    @Test
    fun textCardIsAddedAndEdited() = uiAutomator {
        openTestHouseBoard(house)
        addCard(R.string.card_type_text)

        elementDescribedAs(appString(R.string.empty_text_card_description)).click()
        onElement { className == EDIT_TEXT }.setText("Buy milk")
        clickDone()
        elementDescribedAs(appString(R.string.text_card_description, "Buy milk")).click()
        onElement { className == EDIT_TEXT }.setText("Buy oat milk")
        clickDone()

        elementDescribedAs(appString(R.string.text_card_description, "Buy oat milk"))
    }

    @Test
    fun drawingCardIsAddedAndEdited() = uiAutomator {
        openTestHouseBoard(house)
        addCard(R.string.card_type_drawing)

        elementDescribedAs(appString(R.string.empty_drawing_card_description)).click()
        elementDescribedAs(appString(R.string.drawing_area)).swipe(Direction.RIGHT, 0.6f)
        clickDone()
        elementDescribedAs(drawingCardDescription(strokeCount = 1)).click()
        elementDescribedAs(appString(R.string.drawing_area)).swipe(Direction.DOWN, 0.6f)
        clickDone()

        elementDescribedAs(drawingCardDescription(strokeCount = 2))
    }

    @Test
    fun listCardIsAddedAndItsItemChecked() = uiAutomator {
        openTestHouseBoard(house)
        addCard(R.string.card_type_list)

        elementDescribedAs(appString(R.string.empty_list_card_description)).click()
        elementWithText(appString(R.string.new_list_item))
        val textFields = onElements { className == EDIT_TEXT }
        // Tapped first like a person would: the title is sent when the next field takes the focus.
        textFields[0].click()
        textFields[0].setText("Shopping")
        textFields[1].click()
        textFields[1].setText("Milk")
        clickDone()
        val uncheckedList = appString(R.string.list_card_description, "Shopping", 0, 1)
        elementDescribedAs(uncheckedList).click()
        onElement { className == CHECKBOX && contentDescription?.toString() == "Milk" }.click()
        clickDone()

        elementDescribedAs(appString(R.string.list_card_description, "Shopping", 1, 1))
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.TIRAMISU)
    fun withoutNetworkTheBoardIsViewOnlyAndReconnectsAfterwards() = uiAutomator {
        openTestHouseBoard(house)
        addCard(R.string.card_type_text)
        elementDescribedAs(appString(R.string.empty_text_card_description)).click()
        onElement { className == EDIT_TEXT }.setText("Seen offline")
        clickDone()
        val cardDescription = appString(R.string.text_card_description, "Seen offline")
        elementDescribedAs(cardDescription)

        cutAppOffNetwork()
        try {
            elementWithText(appString(R.string.view_only_without_connection), timeoutMs = 40_000)
            val cardSeenOffline = elementDescribedAs(cardDescription)
            assertFalse(cardSeenOffline.isClickable)
        } finally {
            giveAppNetworkBack()
        }

        elementDescribedAs(appString(R.string.member_online, MEMBER_NAME), timeoutMs = 60_000)
    }
}

// Waits for the element up to the given time and fails the test when it does not appear.
private fun UiAutomatorTestScope.elementDescribedAs(description: String, timeoutMs: Long = 10_000) =
    onElement(timeoutMs) { contentDescription?.toString() == description }

private fun UiAutomatorTestScope.elementWithText(text: String, timeoutMs: Long = 10_000) =
    onElement(timeoutMs) { textAsString() == text }

private fun UiAutomatorTestScope.clickDone() = elementWithText(appString(R.string.done)).click()

private fun drawingCardDescription(strokeCount: Int): String {
    val appResources = InstrumentationRegistry.getInstrumentation().targetContext.resources
    return appResources.getQuantityString(R.plurals.drawing_card_description, strokeCount, strokeCount)
}

private fun appString(id: Int, vararg arguments: Any): String {
    val appContext = InstrumentationRegistry.getInstrumentation().targetContext
    return appContext.getString(id, *arguments)
}

// Only this app loses the network (Android 13 and newer). Turning the Wi-Fi or airplane mode off and on
// again is not used, because some phones do not join their Wi-Fi again by themselves (D85).
private fun UiAutomatorTestScope.cutAppOffNetwork() {
    device.executeShellCommand("cmd connectivity set-chain3-enabled true")
    device.executeShellCommand("cmd connectivity set-package-networking-enabled false ${BuildConfig.APPLICATION_ID}")
}

private fun UiAutomatorTestScope.giveAppNetworkBack() {
    device.executeShellCommand("cmd connectivity set-package-networking-enabled true ${BuildConfig.APPLICATION_ID}")
    device.executeShellCommand("cmd connectivity set-chain3-enabled false")
}

private fun UiAutomatorTestScope.openTestHouseBoard(house: TestHouse) {
    startApp(BuildConfig.APPLICATION_ID)
    val isTestHouseOpen = onElementOrNull(5_000) { textAsString() == house.name } != null
    if (isTestHouseOpen) return

    leaveHouseIfJoined()
    joinTestHouse(house)
}

// The phone may still be in a house from earlier manual testing or an earlier run.
private fun UiAutomatorTestScope.leaveHouseIfJoined() {
    val houseMenu = onElementOrNull(5_000) { contentDescription?.toString() == appString(R.string.house_menu) }
    if (houseMenu == null) return

    houseMenu.click()
    elementWithText(appString(R.string.leave_house)).click()
    elementWithText(appString(R.string.leave)).click()
}

private fun UiAutomatorTestScope.joinTestHouse(house: TestHouse) {
    elementWithText(appString(R.string.join_house))
    val textFields = onElements { className == EDIT_TEXT }
    textFields[0].setText(house.inviteCode)
    textFields[1].setText(MEMBER_NAME)
    elementWithText(appString(R.string.join_house)).click()
    elementWithText(house.name, timeoutMs = 20_000)
}

private fun UiAutomatorTestScope.addCard(cardTypeNameId: Int) {
    elementDescribedAs(appString(R.string.add_card)).click()
    elementWithText(appString(cardTypeNameId)).click()
}
