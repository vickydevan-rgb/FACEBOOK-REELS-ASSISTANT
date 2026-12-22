package com.vickydevan.fbreelsassistant.automation

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AutomationLogTest {

    @Before
    fun setUp() {
        AutomationLog.clear()
    }

    @After
    fun tearDown() {
        AutomationLog.clear()
    }

    @Test
    fun `success updates the StateFlow observed by the UI`() {
        AutomationLog.success("Facebook Reels Detected")

        val lines = AutomationLog.lines.value
        assertEquals(1, lines.size)
        assertTrue(lines.single().endsWith("[SUCCESS] Facebook Reels Detected"))
    }

    @Test
    fun `info updates the StateFlow observed by the UI`() {
        AutomationLog.info("Accessibility event diterima")

        val lines = AutomationLog.lines.value
        assertEquals(1, lines.size)
        assertTrue(lines.single().endsWith("[INFO] Accessibility event diterima"))
    }

    @Test
    fun `log keeps only the newest lines`() {
        repeat(60) { index -> AutomationLog.info("baris $index") }

        val lines = AutomationLog.lines.value
        assertEquals(50, lines.size)
        assertTrue(lines.last().endsWith("[INFO] baris 59"))
    }

    @Test
    fun `clear empties the StateFlow`() {
        AutomationLog.warn("sesuatu")

        AutomationLog.clear()

        assertEquals(emptyList<String>(), AutomationLog.lines.value)
    }

    @Test
    fun `consecutive identical messages are collapsed`() {
        repeat(5) { AutomationLog.info("Accessibility event diterima") }

        assertEquals(1, AutomationLog.lines.value.size)
    }

    @Test
    fun `same message after a different line is logged again`() {
        AutomationLog.info("sama")
        AutomationLog.info("lain")
        AutomationLog.info("sama")

        assertEquals(3, AutomationLog.lines.value.size)
    }

    @Test
    fun `same text with a different level is not collapsed`() {
        AutomationLog.info("pesan")
        AutomationLog.warn("pesan")

        assertEquals(2, AutomationLog.lines.value.size)
    }
}
