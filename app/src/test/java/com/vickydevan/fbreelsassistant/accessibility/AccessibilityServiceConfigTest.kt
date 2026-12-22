package com.vickydevan.fbreelsassistant.accessibility

import android.accessibilityservice.AccessibilityServiceInfo
import android.view.accessibility.AccessibilityEvent
import com.vickydevan.fbreelsassistant.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.xmlpull.v1.XmlPullParser

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@ConscryptMode(ConscryptMode.Mode.OFF)
class AccessibilityServiceConfigTest {

    @Test
    fun `config keeps Facebook and enables event diagnostics capabilities`() {
        val context = RuntimeEnvironment.getApplication()
        val parser = context.resources.getXml(R.xml.accessibility_service_config)
        while (parser.eventType != XmlPullParser.START_TAG) {
            parser.next()
        }

        assertEquals("accessibility-service", parser.name)

        val packageNames = parser.getAttributeValue(ANDROID_NS, "packageNames")
        assertNotNull(packageNames)
        val configuredPackages = packageNames!!.split(",").map { it.trim() }.toSet()
        assertEquals(
            setOf("com.facebook.katana", context.packageName),
            configuredPackages,
        )

        val eventTypes = parser.getAttributeIntValue(ANDROID_NS, "accessibilityEventTypes", 0)
        assertTrue(eventTypes and AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED != 0)
        assertTrue(eventTypes and AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED != 0)
        assertTrue(eventTypes and AccessibilityEvent.TYPE_VIEW_SCROLLED != 0)
        assertTrue(eventTypes and AccessibilityEvent.TYPE_WINDOWS_CHANGED != 0)
        assertTrue(eventTypes and AccessibilityEvent.TYPE_VIEW_CLICKED != 0)
        // Every event type requested from Android must also be routed by the
        // service policy, otherwise the configuration would be dead weight.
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

        val flags = parser.getAttributeIntValue(ANDROID_NS, "accessibilityFlags", 0)
        assertTrue(flags and AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS != 0)
        assertTrue(flags and AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS != 0)

        assertTrue(
            parser.getAttributeBooleanValue(ANDROID_NS, "canRetrieveWindowContent", false)
        )
        assertTrue(parser.getAttributeBooleanValue(ANDROID_NS, "canPerformGestures", false))
        assertEquals(100, parser.getAttributeIntValue(ANDROID_NS, "notificationTimeout", 0))
        parser.close()
    }

    private companion object {
        const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
    }
}
