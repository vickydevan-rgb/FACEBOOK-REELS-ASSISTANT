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
}
