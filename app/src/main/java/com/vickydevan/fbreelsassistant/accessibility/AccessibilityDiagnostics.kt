package com.vickydevan.fbreelsassistant.accessibility

import android.view.accessibility.AccessibilityEvent
import com.vickydevan.fbreelsassistant.automation.AutomationLog

/** State of the window that is currently active, as seen by the service. */
data class ActiveWindowInfo(
    val packageName: String?,
    val available: Boolean,
)

/** Which application owns the active window. */
enum class ForegroundTarget { FACEBOOK, ASSISTANT, OTHER, NO_ACTIVE_WINDOW }

/**
 * Diagnostics for accessibility events.
 *
 * Every accepted event writes one summary line containing the event type, the
 * event package, the active window package and whether the active window root
 * could be read. A foreground change is written as one extra line. Identical
 * events are throttled so Facebook's frequent content-changed events cannot
 * flood the activity log.
 *
 * The class is intentionally free of Android dependencies: the service passes
 * the event type name and reads `rootInActiveWindow` lazily through
 * [onEvent]'s provider, which is only invoked for events that are not
 * throttled.
 */
class AccessibilityDiagnostics(
    private val assistantPackage: String,
    private val facebookPackage: String,
    private val log: (String) -> Unit = AutomationLog::info,
    private val errorLog: (String) -> Unit = AutomationLog::error,
    private val now: () -> Long = { System.nanoTime() / 1_000_000L },
    private val throttleMs: Long = DEFAULT_THROTTLE_MS,
) {

    private var connected = false
    private var lastEventKey: String? = null
    private var lastEventAt: Long? = null
    private var lastForegroundKey: String? = null

    fun onServiceConnected() {
        connected = true
        resetEventThrottle()
        lastForegroundKey = null
        log("Accessibility Service Connected")
    }

    fun onServiceDisconnected() {
        connected = false
        resetEventThrottle()
        lastForegroundKey = null
        log("Layanan aksesibilitas terputus")
    }

    /**
     * Records one accessibility event.
     *
     * @param activeWindow invoked only when the event is not throttled, so the
     * caller does not pay for a window query on every repeated event.
     */
    fun onEvent(
        eventType: Int,
        eventTypeName: String,
        eventPackage: String?,
        activeWindow: () -> ActiveWindowInfo,
    ) {
        if (!connected) return

        val nowMs = now()
        val eventKey = "$eventType|$eventPackage"
        val lastAt = lastEventAt
        if (eventKey == lastEventKey && lastAt != null && nowMs - lastAt < throttleMs) {
            return
        }
        lastEventKey = eventKey
        lastEventAt = nowMs

        val window = try {
            activeWindow()
        } catch (throwable: Throwable) {
            errorLog(
                "Gagal membaca active window: " +
                    (throwable.message ?: throwable.javaClass.simpleName)
            )
            ActiveWindowInfo(packageName = null, available = false)
        }

        val windowPackage = window.packageName ?: PACKAGE_UNAVAILABLE
        val windowState = if (window.available) "" else " (tidak tersedia)"
        log(
            "Event $eventTypeName: ${eventPackage ?: PACKAGE_UNKNOWN} " +
                "| window: $windowPackage$windowState"
        )

        // Facebook-specific, user-facing summaries of the most important events.
        // These share the event throttle so repeated content-changed / scroll
        // events cannot flood the activity log.
        if (eventPackage == facebookPackage) {
            when (eventType) {
                AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
                AccessibilityEvent.TYPE_WINDOWS_CHANGED -> log("Facebook Window Changed")
                AccessibilityEvent.TYPE_VIEW_SCROLLED -> log("Facebook Scroll Event Received")
                else -> Unit
            }
        }

        val foreground = classifyForeground(window)
        val foregroundKey = "${foreground.name}|${window.packageName.orEmpty()}"
        if (foregroundKey == lastForegroundKey) return
        lastForegroundKey = foregroundKey
        when (foreground) {
            ForegroundTarget.FACEBOOK -> log("Facebook Package Detected")
            ForegroundTarget.ASSISTANT -> log("Aplikasi Assistant foreground")
            ForegroundTarget.OTHER -> log("Aplikasi lain foreground: ${window.packageName}")
            ForegroundTarget.NO_ACTIVE_WINDOW -> Unit
        }
    }

    fun classifyForeground(window: ActiveWindowInfo): ForegroundTarget {
        val packageName = window.packageName
        if (!window.available || packageName.isNullOrBlank()) {
            return ForegroundTarget.NO_ACTIVE_WINDOW
        }
        return when (packageName) {
            facebookPackage -> ForegroundTarget.FACEBOOK
            assistantPackage -> ForegroundTarget.ASSISTANT
            else -> ForegroundTarget.OTHER
        }
    }

    private fun resetEventThrottle() {
        lastEventKey = null
        lastEventAt = null
    }

    companion object {
        const val DEFAULT_THROTTLE_MS = 1_500L
        const val PACKAGE_UNKNOWN = "tidak diketahui"
        const val PACKAGE_UNAVAILABLE = "tidak tersedia"
    }
}
