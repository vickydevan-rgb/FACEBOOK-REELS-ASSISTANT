package com.vickydevan.fbreelsassistant.automation

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AutomationControllerTest {

    @Before
    fun setUp() = AutomationController.resetForTesting()

    @After
    fun tearDown() = AutomationController.resetForTesting()

    @Test
    fun `start from idle runs and opens a new generation`() {
        val before = AutomationController.currentGeneration
        AutomationController.start()

        assertEquals(AutomationStatus.RUNNING, AutomationController.status.value)
        assertEquals(before + 1, AutomationController.currentGeneration)
        assertTrue(
            AutomationController.isGenerationCurrent(AutomationController.currentGeneration)
        )
    }

    @Test
    fun `pause keeps the generation and start resumes it`() {
        AutomationController.start()
        val generation = AutomationController.currentGeneration

        AutomationController.pause()
        assertEquals(AutomationStatus.PAUSED, AutomationController.status.value)
        assertTrue(AutomationController.isGenerationCurrent(generation))

        AutomationController.start()
        assertEquals(AutomationStatus.RUNNING, AutomationController.status.value)
        assertEquals(generation, AutomationController.currentGeneration)
    }

    @Test
    fun `stop invalidates the running generation`() {
        AutomationController.start()
        val generation = AutomationController.currentGeneration

        AutomationController.stop()
        assertEquals(AutomationStatus.IDLE, AutomationController.status.value)
        assertFalse(AutomationController.isGenerationCurrent(generation))
        assertNotEquals(generation, AutomationController.currentGeneration)
    }

    @Test
    fun `start after stop creates a fresh generation`() {
        AutomationController.start()
        val first = AutomationController.currentGeneration
        AutomationController.stop()
        AutomationController.start()
        val second = AutomationController.currentGeneration

        assertNotEquals(first, second)
        assertTrue(AutomationController.isGenerationCurrent(second))
    }

    @Test
    fun `pause from idle does nothing`() {
        AutomationController.pause()
        assertEquals(AutomationStatus.IDLE, AutomationController.status.value)
    }

    @Test
    fun `stats count up and reset`() {
        AutomationController.incrementReels()
        AutomationController.incrementReels()
        AutomationController.incrementLikes()
        AutomationController.incrementComments()

        val stats = AutomationController.stats.value
        assertEquals(2, stats.reelsProcessed)
        assertEquals(1, stats.likesGiven)
        assertEquals(1, stats.commentsSent)

        AutomationController.resetStats()
        assertEquals(AutomationStats(), AutomationController.stats.value)
    }
}
