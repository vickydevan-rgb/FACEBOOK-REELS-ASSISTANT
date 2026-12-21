package com.vickydevan.fbreelsassistant.accessibility

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import com.vickydevan.fbreelsassistant.FbReelsApplication
import com.vickydevan.fbreelsassistant.automation.AutomationController
import com.vickydevan.fbreelsassistant.automation.AutomationLog
import com.vickydevan.fbreelsassistant.automation.ReelsAutomationEngine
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
        AutomationLog.info("Layanan aksesibilitas terhubung")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() {
        AutomationLog.warn("Layanan diinterupsi - otomatisasi dijeda")
        AutomationController.pause()
    }

    override fun onDestroy() {
        engine?.detach()
        serviceScope.cancel()
        AutomationController.stop()
        AutomationLog.info("Layanan aksesibilitas terputus")
        super.onDestroy()
    }
}
