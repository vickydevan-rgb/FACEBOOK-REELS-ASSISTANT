package com.vickydevan.fbreelsassistant.accessibility

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.accessibility.AccessibilityManager

/** Checks whether our accessibility service is enabled and opens the settings. */
object AccessibilityUtils {

    fun isServiceEnabled(context: Context): Boolean {
        val manager = context.getSystemService(AccessibilityManager::class.java) ?: return false
        if (!manager.isEnabled) return false

        val enabledServices = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ) ?: return false

        val component = "${context.packageName}/${FacebookReelsAccessibilityService::class.java.name}"
        return enabledServices.split(':').any { it.equals(component, ignoreCase = true) } ||
            enabledServices.contains(FacebookReelsAccessibilityService::class.java.name, ignoreCase = true)
    }

    fun openAccessibilitySettings(context: Context) {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }
}
