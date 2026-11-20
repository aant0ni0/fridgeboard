package com.fridgeboard.sync

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class ReconnectBackoffTest {
    @Test
    fun `each wait doubles until it reaches ten seconds`() {
        val backoff = ReconnectBackoff(random = MiddleRandom)

        val delays = List(7) { backoff.nextDelay() }

        val expected = listOf(500.milliseconds, 1.seconds, 2.seconds, 4.seconds, 8.seconds, 10.seconds, 10.seconds)
        assertEquals(expected, delays)
    }

    @Test
    fun `random part changes a wait by at most twenty percent`() {
        val backoff = ReconnectBackoff(random = Random(seed = 1))

        repeat(100) {
            val delay = backoff.nextDelay()
            backoff.reset()
            assertTrue(delay in 400.milliseconds..600.milliseconds, "delay $delay")
        }
    }

    @Test
    fun `random part never makes a wait longer than ten seconds`() {
        val backoff = ReconnectBackoff(random = Random(seed = 1))

        val delays = List(100) { backoff.nextDelay() }

        assertTrue(delays.all { delay -> delay <= 10.seconds })
    }

    @Test
    fun `reset starts again from half a second`() {
        val backoff = ReconnectBackoff(random = MiddleRandom)
        repeat(4) { backoff.nextDelay() }

        backoff.reset()

        assertEquals(500.milliseconds, backoff.nextDelay())
    }
}

private object MiddleRandom : Random() {
    override fun nextBits(bitCount: Int): Int = 0

    override fun nextDouble(from: Double, until: Double): Double = 0.0
}
