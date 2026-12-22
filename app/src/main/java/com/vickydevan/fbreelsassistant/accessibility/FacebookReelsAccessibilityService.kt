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
            val disposition = AccessibilityEventPolicy.classify(
                eventType = event.eventType,
                eventPackage = eventPackage,
                assistantPackage = packageName,
                facebookPackage = ReelsDetector.FACEBOOK_PACKAGE,
            )
            if (disposition == AccessibilityEventDisposition.IGNORE) return

            // The diagnostics object throttles identical events and reads the
            // active window lazily, so this stays cheap on the callback thread.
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

            if (disposition == AccessibilityEventDisposition.FACEBOOK) {
                // Only a wake-up signal: the engine's single loop runs the
                // actual detection, so events and polling never process twice.
                engine?.onFacebookAccessibilityEvent()
            }
        } catch (throwable: Throwable) {
            AutomationLog.error(
                "Gagal memproses accessibility event: " +
                    (throwable.message ?: throwable.javaClass.simpleName)
            )
        }
    }

    override fun onInterrupt() {
        AutomationLog.info("Automation Paused")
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
