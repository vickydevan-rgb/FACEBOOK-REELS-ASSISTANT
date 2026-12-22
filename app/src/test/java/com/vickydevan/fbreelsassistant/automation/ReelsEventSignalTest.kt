package com.vickydevan.fbreelsassistant.automation

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReelsEventSignalTest {

    @Test
    fun `a burst of events wakes the loop exactly once`() = runBlocking {
        val signal = ReelsEventSignal()

        repeat(5) { signal.publish() }

        assertTrue(signal.await(timeoutMs = 100))
        assertFalse("the burst must be coalesced", signal.await(timeoutMs = 20))
    }

    @Test
    fun `waiting without an event times out`() = runBlocking {
        val signal = ReelsEventSignal()

        assertFalse(signal.await(timeoutMs = 10))
    }

    @Test
    fun `clear drops pending events`() = runBlocking {
        val signal = ReelsEventSignal()

        signal.publish()
        signal.clear()

        assertFalse(signal.await(timeoutMs = 10))
    }
}
