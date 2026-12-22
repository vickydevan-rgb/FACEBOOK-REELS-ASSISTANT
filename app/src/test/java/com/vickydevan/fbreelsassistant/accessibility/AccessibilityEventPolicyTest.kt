package com.vickydevan.fbreelsassistant.accessibility

import android.view.accessibility.AccessibilityEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccessibilityEventPolicyTest {

    private fun classify(eventType: Int, eventPackage: String?) =
        AccessibilityEventPolicy.classify(
            eventType = eventType,
            eventPackage = eventPackage,
            assistantPackage = ASSISTANT_PACKAGE,
            facebookPackage = FACEBOOK_PACKAGE,
        )

    @Test
    fun `facebook detection events are forwarded to the automation`() {
        val types = listOf(
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
            AccessibilityEvent.TYPE_VIEW_SCROLLED,
            AccessibilityEvent.TYPE_WINDOWS_CHANGED,
            AccessibilityEvent.TYPE_VIEW_CLICKED,
        )
        types.forEach { type ->
            assertEquals(
                "type $type",
                AccessibilityEventDisposition.FACEBOOK,
                classify(type, FACEBOOK_PACKAGE),
            )
        }
    }

    @Test
    fun `facebook event of an unrelated type is diagnostic only`() {
        assertEquals(
            AccessibilityEventDisposition.DIAGNOSTIC,
            classify(AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED, FACEBOOK_PACKAGE),
        )
    }

    @Test
    fun `assistant foreground events are diagnostic but content changes are ignored`() {
        assertEquals(
            AccessibilityEventDisposition.DIAGNOSTIC,
            classify(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED, ASSISTANT_PACKAGE),
        )
        assertEquals(
            AccessibilityEventDisposition.DIAGNOSTIC,
            classify(AccessibilityEvent.TYPE_WINDOWS_CHANGED, ASSISTANT_PACKAGE),
        )
        assertEquals(
            AccessibilityEventDisposition.IGNORE,
            classify(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED, ASSISTANT_PACKAGE),
        )
    }

    @Test
    fun `other applications are never forwarded to detection`() {
        val types = listOf(
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
            AccessibilityEvent.TYPE_VIEW_SCROLLED,
            AccessibilityEvent.TYPE_WINDOWS_CHANGED,
        )
        types.forEach { type ->
            assertEquals(
                "type $type",
                AccessibilityEventDisposition.DIAGNOSTIC,
                classify(type, OTHER_PACKAGE),
            )
        }
    }

    @Test
    fun `missing package is never forwarded to detection`() {
        assertEquals(
            AccessibilityEventDisposition.DIAGNOSTIC,
            classify(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED, null),
        )
    }

    @Test
    fun `detection event types include window content scroll windows and click changes`() {
        assertTrue(
            AccessibilityEventPolicy.isDetectionEventType(
                AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
            )
        )
        assertTrue(
            AccessibilityEventPolicy.isDetectionEventType(
                AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
            )
        )
        assertTrue(
            AccessibilityEventPolicy.isDetectionEventType(AccessibilityEvent.TYPE_VIEW_SCROLLED)
        )
        assertTrue(
            AccessibilityEventPolicy.isDetectionEventType(AccessibilityEvent.TYPE_WINDOWS_CHANGED)
        )
        assertTrue(
            AccessibilityEventPolicy.isDetectionEventType(AccessibilityEvent.TYPE_VIEW_CLICKED)
        )
        assertFalse(
            AccessibilityEventPolicy.isDetectionEventType(AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED)
        )
    }

    private companion object {
        const val FACEBOOK_PACKAGE = "com.facebook.katana"
        const val ASSISTANT_PACKAGE = "com.vickydevan.fbreelsassistant"
        const val OTHER_PACKAGE = "com.example.other"
    }
}
