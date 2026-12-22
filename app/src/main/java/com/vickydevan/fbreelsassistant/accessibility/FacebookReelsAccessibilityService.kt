package com.vickydevan.fbreelsassistant.accessibility

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import com.vickydevan.fbreelsassistant.FbReelsApplication
import com.vickydevan.fbreelsassistant.automation.AutomationController
import com.vickydevan.fbreelsassistant.automation.AutomationLog
import com.vickydevan.fbreelsassistant.automation.ReelsAutomationEngine
import com.vickydevan.fbreelsassistant.automation.ReelsDetector
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/**
 * Accessibility service entry point. It only reads the active window while the
 * user has started the automation; the engine performs all actions.
 */
class FacebookReelsAccessibilityService : AccessibilityService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var engine: ReelsAutomationEngine? = null
    private val diagnostics by lazy {
        AccessibilityDiagnostics(
            assistantPackage = packageName,
            facebookPackage = ReelsDetector.FACEBOOK_PACKAGE,
        )
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        val app = application as FbReelsApplication
        engine = ReelsAutomationEngine(
            service = this,
            scope = serviceScope,
            settingsRepository = app.settingsRepository,
            templateRepository = app.templateRepository,
            historyStore = app.reelHistoryStore,
        ).also { it.attach() }
        diagnostics.onServiceConnected()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        try {
            val eventPackage = event.packageName?.toString()
            // Events from our own UI are only interesting when the foreground
            // app actually changes. Skipping content changes also prevents the
            // log TextView update from feeding events back into the log.
            if (eventPackage == packageName && !isForegroundEvent(event.eventType)) return

            diagnostics.onEvent(
                eventType = event.eventType,
                eventTypeName = AccessibilityEvent.eventTypeToString(event.eventType),
                eventPackage = eventPackage,
            ) {
                val root = rootInActiveWindow
                ActiveWindowInfo(
                    packageName = root?.packageName?.toString(),
                    available = root != null,
                )
            }
        } catch (throwable: Throwable) {
            AutomationLog.error(
                "Gagal memproses accessibility event: " +
                    (throwable.message ?: throwable.javaClass.simpleName)
            )
        }
    }

    private fun isForegroundEvent(eventType: Int): Boolean =
        eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
            eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED

    override fun onInterrupt() {
        AutomationLog.warn("Layanan diinterupsi - otomatisasi dijeda")
        AutomationController.pause()
    }

    override fun onDestroy() {
        engine?.detach()
        serviceScope.cancel()
        AutomationController.stop()
        diagnostics.onServiceDisconnected()
        super.onDestroy()
    }
}
