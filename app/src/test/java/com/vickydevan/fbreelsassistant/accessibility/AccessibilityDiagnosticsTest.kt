package com.vickydevan.fbreelsassistant.accessibility

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import android.view.accessibility.AccessibilityEvent

class AccessibilityDiagnosticsTest {

    private val logs = mutableListOf<String>()
    private var clock = 0L
    private lateinit var diagnostics: AccessibilityDiagnostics

    @Before
    fun setUp() {
        logs.clear()
        clock = 0L
        diagnostics = AccessibilityDiagnostics(
            assistantPackage = ASSISTANT_PACKAGE,
            facebookPackage = FACEBOOK_PACKAGE,
            log = { logs += it },
            errorLog = { logs += "ERROR: $it" },
            now = { clock },
            throttleMs = 1_000L,
        )
        diagnostics.onServiceConnected()
        logs.clear()
    }

    private fun sendEvent(
        eventType: Int = TYPE_WINDOW_STATE_CHANGED,
        eventTypeName: String = "TYPE_WINDOW_STATE_CHANGED",
        eventPackage: String? = FACEBOOK_PACKAGE,
        activeWindow: () -> ActiveWindowInfo = {
            ActiveWindowInfo(packageName = FACEBOOK_PACKAGE, available = true)
        },
    ) {
        diagnostics.onEvent(eventType, eventTypeName, eventPackage, activeWindow)
    }

    @Test
    fun `service connection is logged without claiming Facebook is detected`() {
        diagnostics.onServiceConnected()

        assertTrue(logs.contains("Accessibility Service Connected"))
        assertFalse(logs.contains("Facebook foreground terdeteksi"))
        assertFalse(logs.contains("Facebook Package Detected"))
    }

    @Test
    fun `Facebook event records type package and active window`() {
        sendEvent()

        assertTrue(
            logs.contains(
                "Event TYPE_WINDOW_STATE_CHANGED: $FACEBOOK_PACKAGE | window: $FACEBOOK_PACKAGE"
            )
        )
        assertTrue(logs.contains("Facebook Package Detected"))
        assertTrue(logs.contains("Facebook Window Changed"))
    }

    @Test
    fun `Facebook scroll event is logged`() {
        sendEvent(
            eventType = AccessibilityEvent.TYPE_VIEW_SCROLLED,
            eventTypeName = "TYPE_VIEW_SCROLLED",
        )

        assertTrue(logs.contains("Facebook Scroll Event Received"))
    }

    @Test
    fun `Facebook window change is logged`() {
        sendEvent(
            eventType = AccessibilityEvent.TYPE_WINDOWS_CHANGED,
            eventTypeName = "TYPE_WINDOWS_CHANGED",
        )

        assertTrue(logs.contains("Facebook Window Changed"))
    }

    @Test
    fun `null active window is reported and not treated as Facebook`() {
        sendEvent(activeWindow = { ActiveWindowInfo(packageName = null, available = false) })

        assertTrue(
            logs.contains(
                "Event TYPE_WINDOW_STATE_CHANGED: $FACEBOOK_PACKAGE " +
                    "| window: ${AccessibilityDiagnostics.PACKAGE_UNAVAILABLE} (tidak tersedia)"
            )
        )
        assertFalse(logs.contains("Facebook foreground terdeteksi"))
    }

    @Test
    fun `active window read failure is handled without crashing`() {
        sendEvent(activeWindow = { throw IllegalStateException("boom") })

        assertTrue(logs.any { it.startsWith("ERROR: Gagal membaca active window: boom") })
        assertTrue(
            logs.any {
                it.contains("window: ${AccessibilityDiagnostics.PACKAGE_UNAVAILABLE} (tidak tersedia)")
            }
        )
        assertFalse(logs.contains("Facebook foreground terdeteksi"))
    }

    @Test
    fun `Assistant foreground is distinguished from Facebook`() {
        sendEvent(
            eventPackage = ASSISTANT_PACKAGE,
            activeWindow = { ActiveWindowInfo(packageName = ASSISTANT_PACKAGE, available = true) },
        )

        assertTrue(logs.contains("Aplikasi Assistant foreground"))
        assertFalse(logs.contains("Facebook foreground terdeteksi"))
    }

    @Test
    fun `other application foreground is reported by package`() {
        sendEvent(
            eventPackage = OTHER_PACKAGE,
            activeWindow = { ActiveWindowInfo(packageName = OTHER_PACKAGE, available = true) },
        )

        assertTrue(logs.contains("Aplikasi lain foreground: $OTHER_PACKAGE"))
        assertFalse(logs.contains("Facebook foreground terdeteksi"))
    }

    @Test
    fun `repeated identical events do not flood the log`() {
        sendEvent()
        val afterFirst = logs.size

        sendEvent()
        sendEvent()
        sendEvent()

        assertEquals(afterFirst, logs.size)
        assertEquals(1, logs.count { it.startsWith("Event ") })
    }

    @Test
    fun `throttled event is logged again after the throttle window`() {
        sendEvent()
        clock += 1_500L
        sendEvent()

        assertEquals(2, logs.count { it.startsWith("Event ") })
    }

    @Test
    fun `foreground transition is logged once per change`() {
        sendEvent()
        clock += 1_500L
        sendEvent()
        clock += 1_500L
        sendEvent(
            eventPackage = ASSISTANT_PACKAGE,
            activeWindow = { ActiveWindowInfo(packageName = ASSISTANT_PACKAGE, available = true) },
        )
        clock += 1_500L
        sendEvent()

        assertEquals(2, logs.count { it == "Facebook Package Detected" })
        assertEquals(1, logs.count { it == "Aplikasi Assistant foreground" })
    }

    @Test
    fun `service disconnect is logged and later events are ignored`() {
        diagnostics.onServiceDisconnected()
        assertTrue(logs.contains("Layanan aksesibilitas terputus"))

        val afterDisconnect = logs.size
        sendEvent()

        assertEquals(afterDisconnect, logs.size)
    }

    @Test
    fun `foreground classification covers every target`() {
        assertEquals(
            ForegroundTarget.FACEBOOK,
            diagnostics.classifyForeground(ActiveWindowInfo(FACEBOOK_PACKAGE, true)),
        )
        assertEquals(
            ForegroundTarget.ASSISTANT,
            diagnostics.classifyForeground(ActiveWindowInfo(ASSISTANT_PACKAGE, true)),
        )
        assertEquals(
            ForegroundTarget.OTHER,
            diagnostics.classifyForeground(ActiveWindowInfo(OTHER_PACKAGE, true)),
        )
        assertEquals(
            ForegroundTarget.NO_ACTIVE_WINDOW,
            diagnostics.classifyForeground(ActiveWindowInfo(null, false)),
        )
    }

    private companion object {
        const val FACEBOOK_PACKAGE = "com.facebook.katana"
        const val ASSISTANT_PACKAGE = "com.vickydevan.fbreelsassistant"
        const val OTHER_PACKAGE = "com.example.other"
        const val TYPE_WINDOW_STATE_CHANGED = 0x20
    }
}
