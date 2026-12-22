package com.vickydevan.fbreelsassistant.accessibility

import android.content.Context
import android.provider.Settings
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@ConscryptMode(ConscryptMode.Mode.OFF)
class AccessibilityUtilsTest {

    private lateinit var context: Context
    private lateinit var packageName: String
    private lateinit var serviceClass: String

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        packageName = context.packageName
        serviceClass = FacebookReelsAccessibilityService::class.java.name
        Settings.Secure.putString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            null,
        )
    }

    @After
    fun tearDown() {
        Settings.Secure.putString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            null,
        )
    }

    @Test
    fun `full component entry is recognised`() {
        val entry = "$packageName/$serviceClass"
        assertTrue(AccessibilityUtils.matchesServiceEntry(entry, packageName, serviceClass))
    }

    @Test
    fun `short component entry from Settings is recognised`() {
        val entry = "$packageName/.accessibility.FacebookReelsAccessibilityService"
        assertTrue(AccessibilityUtils.matchesServiceEntry(entry, packageName, serviceClass))
    }

    @Test
    fun `other services and empty entries are rejected`() {
        assertFalse(
            AccessibilityUtils.matchesServiceEntry(
                "com.other.app/com.other.app.OtherService",
                packageName,
                serviceClass,
            )
        )
        assertFalse(AccessibilityUtils.matchesServiceEntry("", packageName, serviceClass))
    }

    @Test
    fun `isServiceEnabled reads the short Settings entry`() {
        val entry = "$packageName/.accessibility.FacebookReelsAccessibilityService"
        Settings.Secure.putString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            entry,
        )
        assertTrue(AccessibilityUtils.isServiceEnabled(context))
    }

    @Test
    fun `isServiceEnabled returns false when the service is not listed`() {
        assertFalse(AccessibilityUtils.isServiceEnabled(context))
    }
}
