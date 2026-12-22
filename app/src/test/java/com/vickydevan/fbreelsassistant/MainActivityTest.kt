package com.vickydevan.fbreelsassistant

import android.app.Dialog
import android.os.Looper
import android.widget.TextView
import com.google.android.material.button.MaterialButton
import com.google.android.material.materialswitch.MaterialSwitch
import com.vickydevan.fbreelsassistant.automation.AutomationController
import com.vickydevan.fbreelsassistant.automation.AutomationLog
import com.vickydevan.fbreelsassistant.automation.AutomationStatus
import com.vickydevan.fbreelsassistant.data.CommentTemplateRepository
import com.vickydevan.fbreelsassistant.data.SettingsRepository
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@ConscryptMode(ConscryptMode.Mode.OFF)
class MainActivityTest {

    private lateinit var controller: ActivityController<MainActivity>
    private lateinit var activity: MainActivity
    private lateinit var settings: SettingsRepository
    private lateinit var templates: CommentTemplateRepository

    @Before
    fun setUp() {
        AutomationController.resetForTesting()
        AutomationLog.clear()
        controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        activity = controller.get()
        idle()
        val app = activity.application as FbReelsApplication
        settings = app.settingsRepository
        templates = app.templateRepository
    }

    @After
    fun tearDown() {
        controller.pause().stop().destroy()
        AutomationController.resetForTesting()
        AutomationLog.clear()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    @Test
    fun `control panel starts idle`() {
        assertEquals(AutomationStatus.IDLE, AutomationController.status.value)
        assertEquals(
            "Berhenti",
            activity.findViewById<TextView>(R.id.tvAutomationStatus).text.toString(),
        )
        assertTrue(activity.findViewById<MaterialButton>(R.id.btnStart).isEnabled)
        assertFalse(activity.findViewById<MaterialButton>(R.id.btnPause).isEnabled)
        assertFalse(activity.findViewById<MaterialButton>(R.id.btnStop).isEnabled)
    }

    @Test
    fun `start without accessibility service shows a dialog and stays idle`() {
        activity.findViewById<MaterialButton>(R.id.btnStart).performClick()
        idle()

        assertEquals(AutomationStatus.IDLE, AutomationController.status.value)
        val dialog: Dialog? = ShadowDialog.getLatestDialog()
        assertNotNull(dialog)
        assertTrue(dialog!!.isShowing)
        dialog.dismiss()
    }

    @Test
    fun `comments switch is persisted in settings`() {
        val switch = activity.findViewById<MaterialSwitch>(R.id.switchComments)
        assertFalse(settings.settings.value.commentsEnabled)

        switch.performClick()
        idle()

        assertTrue(settings.settings.value.commentsEnabled)
    }

    @Test
    fun `stats are rendered from the controller`() {
        AutomationController.incrementReels()
        AutomationController.incrementReels()
        AutomationController.incrementLikes()
        idle()

        assertEquals("2", activity.findViewById<TextView>(R.id.tvStatReels).text.toString())
        assertEquals("1", activity.findViewById<TextView>(R.id.tvStatLikes).text.toString())
        assertEquals("0", activity.findViewById<TextView>(R.id.tvStatComments).text.toString())
    }

    @Test
    fun `activity log renders AutomationLog updates`() {
        AutomationLog.info("Accessibility event diterima")
        idle()

        val logView = activity.findViewById<TextView>(R.id.tvLog)
        assertTrue(logView.text.toString().contains("Accessibility event diterima"))
    }

    @Test
    fun `template list is exposed to the main screen`() {
        templates.add("Komentar dari test")

        assertEquals(1, templates.templates.value.size)
        idle()
        // The dropdown is populated through the templates StateFlow.
        val dropdown = activity.findViewById<android.widget.AutoCompleteTextView>(R.id.actTemplate)
        assertEquals(1, dropdown.adapter?.count)
    }
}
