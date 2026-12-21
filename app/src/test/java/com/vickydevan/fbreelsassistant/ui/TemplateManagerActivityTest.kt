package com.vickydevan.fbreelsassistant.ui

import android.os.Looper
import android.view.View
import android.widget.EditText
import androidx.appcompat.app.AlertDialog
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.vickydevan.fbreelsassistant.FbReelsApplication
import com.vickydevan.fbreelsassistant.R
import com.vickydevan.fbreelsassistant.data.CommentTemplateRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@ConscryptMode(ConscryptMode.Mode.OFF)
class TemplateManagerActivityTest {

    private lateinit var repository: CommentTemplateRepository

    @Before
    fun setUp() {
        val app = RuntimeEnvironment.getApplication() as FbReelsApplication
        repository = app.templateRepository
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    @Test
    fun `existing templates are listed`() {
        repository.add("Halo, keren!")

        val activity = Robolectric.buildActivity(TemplateManagerActivity::class.java)
            .setup()
            .get()
        idle()

        val recycler = activity.findViewById<RecyclerView>(R.id.recyclerTemplates)
        assertEquals(1, recycler.adapter?.itemCount)
        assertEquals(View.GONE, activity.findViewById<View>(R.id.emptyTemplates).visibility)
    }

    @Test
    fun `empty state is visible without templates`() {
        val activity = Robolectric.buildActivity(TemplateManagerActivity::class.java)
            .setup()
            .get()
        idle()

        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.emptyTemplates).visibility)
    }

    @Test
    fun `adding a template through the dialog persists it`() {
        val activity = Robolectric.buildActivity(TemplateManagerActivity::class.java)
            .setup()
            .get()
        idle()

        activity.findViewById<FloatingActionButton>(R.id.fabAdd).performClick()
        idle()

        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        val input = dialog.findViewById<EditText>(R.id.etTemplate)
        input?.setText("Komentar uji dari dialog")
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        idle()

        assertTrue(repository.templates.value.any { it.text == "Komentar uji dari dialog" })
    }
}
