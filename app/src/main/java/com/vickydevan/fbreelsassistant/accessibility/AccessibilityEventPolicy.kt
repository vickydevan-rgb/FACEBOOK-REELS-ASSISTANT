package com.vickydevan.fbreelsassistant.accessibility

import android.view.accessibility.AccessibilityEvent

/** What the accessibility service should do with one event. */
enum class AccessibilityEventDisposition {
    /** Drop the event completely (e.g. our own log/content updates). */
    IGNORE,

    /** Record it in the activity log, but never feed it to the automation. */
    DIAGNOSTIC,

    /** Event belongs to Facebook and may trigger Reels detection. */
    FACEBOOK,
}

/**
 * Pure event routing for [FacebookReelsAccessibilityService].
 *
 * Only events whose package is Facebook are forwarded to the detection loop.
 * Events from the assistant package are kept for foreground diagnostics (the
 * log TextView itself must not feed events back), and events from any other
 * package are diagnostic-only - automation never runs outside Facebook.
 */
object AccessibilityEventPolicy {

    fun classify(
        eventType: Int,
        eventPackage: String?,
        assistantPackage: String,
        facebookPackage: String,
    ): AccessibilityEventDisposition = when (eventPackage) {
        facebookPackage ->
            if (isDetectionEventType(eventType)) {
                AccessibilityEventDisposition.FACEBOOK
            } else {
                AccessibilityEventDisposition.DIAGNOSTIC
            }
        assistantPackage ->
            if (isForegroundEventType(eventType)) {
                AccessibilityEventDisposition.DIAGNOSTIC
            } else {
                AccessibilityEventDisposition.IGNORE
            }
        else -> AccessibilityEventDisposition.DIAGNOSTIC
    }

    /** Event types that can change what is on screen, so detection should re-run. */
    fun isDetectionEventType(eventType: Int): Boolean =
        eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
            eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED ||
            eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED ||
            eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED ||
            eventType == AccessibilityEvent.TYPE_VIEW_CLICKED

    /** Event types that tell us which application is in the foreground. */
    fun isForegroundEventType(eventType: Int): Boolean =
        eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
            eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED
}
