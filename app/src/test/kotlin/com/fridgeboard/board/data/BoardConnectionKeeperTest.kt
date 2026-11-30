package com.fridgeboard.board.data

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.testing.TestLifecycleOwner
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class BoardConnectionKeeperTest {
    @AfterTest
    fun restoreMainDispatcher() {
        Dispatchers.resetMain()
    }

    @Test
    fun `failed connection is tried again after a short wait`() = runTest {
        var attemptCount = 0
        val keeper = keeper { attemptCount++ }
        val app = appShowing(keeper)

        runCurrent()
        assertEquals(1, attemptCount)
        advanceTimeBy(390.milliseconds)
        assertEquals(1, attemptCount)
        advanceTimeBy(300.milliseconds)
        assertEquals(2, attemptCount)

        app.currentState = Lifecycle.State.DESTROYED
    }

    @Test
    fun `app the server refuses as too old stops connecting, also after coming back`() = runTest {
        var attemptCount = 0
        var isUpdateRequired = false
        val keeper = BoardConnectionKeeper(
            connectAndWaitUntilClosed = {
                attemptCount++
                isUpdateRequired = true
            },
            isUpdateRequired = { isUpdateRequired },
            timeSource = testScheduler.timeSource,
        )
        val app = appShowing(keeper)

        advanceTimeBy(30.seconds)
        app.currentState = Lifecycle.State.CREATED
        advanceTimeBy(6.seconds)
        app.currentState = Lifecycle.State.STARTED
        advanceTimeBy(30.seconds)

        assertEquals(1, attemptCount)
        app.currentState = Lifecycle.State.DESTROYED
    }

    @Test
    fun `connection that closes at once makes the waits grow`() = runTest {
        var attemptCount = 0
        val keeper = keeper { attemptCount++ }
        val app = appShowing(keeper)

        advanceTimeBy(4.3.seconds)

        assertEquals(4, attemptCount)
        app.currentState = Lifecycle.State.DESTROYED
    }

    @Test
    fun `stable connection makes the next wait short again`() = runTest {
        val attemptTimes = mutableListOf<Long>()
        val keeper = keeper {
            attemptTimes.add(testScheduler.currentTime)
            if (attemptTimes.size == 4) {
                delay(11.seconds)
            }
        }
        val app = appShowing(keeper)

        advanceTimeBy(20.seconds)

        val stableConnectionEnd = attemptTimes[3] + 11_000
        assertTrue(attemptTimes[4] - stableConnectionEnd <= 600, "attempts at $attemptTimes")
        app.currentState = Lifecycle.State.DESTROYED
    }

    @Test
    fun `connection closes five seconds after the app goes to the background`() = runTest {
        var isConnected = false
        val keeper = keeper { stayConnected { connected -> isConnected = connected } }
        val app = appShowing(keeper)
        runCurrent()

        app.currentState = Lifecycle.State.CREATED
        advanceTimeBy(4.9.seconds)
        assertTrue(isConnected)
        advanceTimeBy(0.2.seconds)
        assertFalse(isConnected)

        app.currentState = Lifecycle.State.DESTROYED
    }

    @Test
    fun `coming back within five seconds keeps the connection`() = runTest {
        var isConnected = false
        var attemptCount = 0
        val keeper = keeper {
            attemptCount++
            stayConnected { connected -> isConnected = connected }
        }
        val app = appShowing(keeper)
        runCurrent()

        app.currentState = Lifecycle.State.CREATED
        advanceTimeBy(3.seconds)
        app.currentState = Lifecycle.State.STARTED
        advanceTimeBy(10.seconds)

        assertTrue(isConnected)
        assertEquals(1, attemptCount)
        app.currentState = Lifecycle.State.DESTROYED
    }

    private fun TestScope.keeper(connectAndWaitUntilClosed: suspend () -> Unit): BoardConnectionKeeper =
        BoardConnectionKeeper(connectAndWaitUntilClosed, timeSource = testScheduler.timeSource)

    private fun TestScope.appShowing(keeper: BoardConnectionKeeper): TestLifecycleOwner {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val app = TestLifecycleOwner(Lifecycle.State.STARTED, UnconfinedTestDispatcher(testScheduler))
        keeper.start(app)
        return app
    }
}

private suspend fun stayConnected(onConnectionChange: (Boolean) -> Unit) {
    onConnectionChange(true)
    try {
        awaitCancellation()
    } finally {
        onConnectionChange(false)
    }
}
