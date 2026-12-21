package com.vickydevan.fbreelsassistant.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppSettingsTest {

    @Test
    fun `normalization clamps intervals`() {
        val tooSmall = AppSettings(scrollIntervalSeconds = 0, commentDelaySeconds = -10).normalized()
        assertEquals(AppSettings.SCROLL_INTERVAL_MIN, tooSmall.scrollIntervalSeconds)
        assertEquals(AppSettings.COMMENT_DELAY_MIN, tooSmall.commentDelaySeconds)

        val tooLarge = AppSettings(scrollIntervalSeconds = 999, commentDelaySeconds = 999).normalized()
        assertEquals(AppSettings.SCROLL_INTERVAL_MAX, tooLarge.scrollIntervalSeconds)
        assertEquals(AppSettings.COMMENT_DELAY_MAX, tooLarge.commentDelaySeconds)
    }

    @Test
    fun `valid values are untouched`() {
        val settings = AppSettings(scrollIntervalSeconds = 12, commentDelaySeconds = 7).normalized()
        assertEquals(12, settings.scrollIntervalSeconds)
        assertEquals(7, settings.commentDelaySeconds)
    }

    @Test
    fun `any automation flag is detected`() {
        assertFalse(AppSettings(
            autoScrollEnabled = false,
            autoLikeEnabled = false,
            commentsEnabled = false,
        ).hasAnyAutomationEnabled())

        assertTrue(AppSettings(
            autoScrollEnabled = false,
            autoLikeEnabled = true,
            commentsEnabled = false,
        ).hasAnyAutomationEnabled())
    }

    @Test
    fun `comment mode parsing falls back to confirm`() {
        assertEquals(CommentMode.AUTO, CommentMode.fromStorage("auto"))
        assertEquals(CommentMode.MANUAL, CommentMode.fromStorage("manual"))
        assertEquals(CommentMode.CONFIRM, CommentMode.fromStorage("confirm"))
        assertEquals(CommentMode.CONFIRM, CommentMode.fromStorage("unknown"))
        assertEquals(CommentMode.CONFIRM, CommentMode.fromStorage(null))
    }

    @Test
    fun `defaults are safe`() {
        val defaults = AppSettings()
        assertFalse(defaults.commentsEnabled)
        assertEquals(CommentMode.CONFIRM, defaults.commentMode)
    }
}
