package com.vickydevan.fbreelsassistant.accessibility

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import android.accessibilityservice.AccessibilityServiceInfo

/** Checks whether our accessibility service is enabled and opens the settings. */
object AccessibilityUtils {

    fun isServiceEnabled(context: Context): Boolean {
        val packageName = context.packageName
        val serviceClass = FacebookReelsAccessibilityService::class.java.name

        // Primary check: ask Android for the currently enabled services. This
        // works regardless of how the service is written in Settings.Secure.
        try {
            val manager = context.getSystemService(AccessibilityManager::class.java)
            if (manager != null && manager.isEnabled) {
                val enabled = manager.getEnabledAccessibilityServiceList(
                    AccessibilityServiceInfo.FEEDBACK_ALL_MASK
                )
                if (enabled.any { info ->
                        val serviceInfo = info.resolveInfo?.serviceInfo
                        serviceInfo != null &&
                            serviceInfo.packageName == packageName &&
                            ComponentName(
                                serviceInfo.packageName,
                                normalizeClassName(serviceInfo.name, serviceInfo.packageName),
                            ).className == serviceClass
                    }
                ) {
                    return true
                }
            }
        } catch (_: RuntimeException) {
            // Fall through to the Settings.Secure check.
        }

        // Fallback: Settings.Secure stores entries either as
        // "package/full.class.Name" or "package/.ShortName".
        val enabledServices = try {
            Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            )
        } catch (_: SecurityException) {
            null
        } ?: return false

        return enabledServices.split(':').any { raw ->
            matchesServiceEntry(raw.trim(), packageName, serviceClass)
        }
    }

    internal fun matchesServiceEntry(
        entry: String,
        packageName: String,
        serviceClass: String,
    ): Boolean {
        if (entry.isEmpty()) return false
        val component = ComponentName.unflattenFromString(entry)
        if (component != null) {
            return component.packageName == packageName &&
                component.className == serviceClass
        }
        val normalized = entry.replace("/", ".")
        return normalized == "$packageName.$serviceClass" ||
            entry.contains(serviceClass, ignoreCase = true)
    }

    private fun normalizeClassName(name: String, packageName: String): String =
        if (name.startsWith(".")) packageName + name else name

    fun openAccessibilitySettings(context: Context) {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }
}
