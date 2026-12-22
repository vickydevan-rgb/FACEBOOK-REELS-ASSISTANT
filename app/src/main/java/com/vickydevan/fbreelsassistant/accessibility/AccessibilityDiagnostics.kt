package com.vickydevan.fbreelsassistant.accessibility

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
 * Every accepted event writes the event type, the event package, the active
 * window package and whether the active window root could be read. Identical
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
        log("Layanan aksesibilitas terhubung")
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

        log("Accessibility event diterima")
        log("Event type: $eventTypeName")
        log("Event package: ${eventPackage ?: PACKAGE_UNKNOWN}")
        log("Active package: ${window.packageName ?: PACKAGE_UNAVAILABLE}")
        log(if (window.available) "Active window: tersedia" else "Active window: tidak tersedia")

        val foreground = classifyForeground(window)
        val foregroundKey = "${foreground.name}|${window.packageName.orEmpty()}"
        if (foregroundKey == lastForegroundKey) return
        lastForegroundKey = foregroundKey
        when (foreground) {
            ForegroundTarget.FACEBOOK -> log("Facebook foreground terdeteksi")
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
