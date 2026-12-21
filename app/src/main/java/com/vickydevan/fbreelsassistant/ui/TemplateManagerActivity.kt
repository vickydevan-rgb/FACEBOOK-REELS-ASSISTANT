package com.vickydevan.fbreelsassistant.ui

import android.app.AlertDialog
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.vickydevan.fbreelsassistant.FbReelsApplication
import com.vickydevan.fbreelsassistant.R
import com.vickydevan.fbreelsassistant.data.CommentTemplate
import com.vickydevan.fbreelsassistant.data.CommentTemplateRepository
import com.vickydevan.fbreelsassistant.data.SettingsRepository
import com.vickydevan.fbreelsassistant.databinding.ActivityTemplateManagerBinding
import com.vickydevan.fbreelsassistant.databinding.DialogCommentTemplateBinding
import kotlinx.coroutines.launch

class TemplateManagerActivity : AppCompatActivity() {

    private lateinit var binding: ActivityTemplateManagerBinding
    private lateinit var templateRepository: CommentTemplateRepository
    private lateinit var settingsRepository: SettingsRepository

    private val adapter = TemplateAdapter(
        onEdit = { editTemplate(it) },
        onDelete = { confirmDelete(it) },
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityTemplateManagerBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applyEdgeToEdgeInsets()

        val app = application as FbReelsApplication
        templateRepository = app.templateRepository
        settingsRepository = app.settingsRepository

        binding.toolbar.setNavigationOnClickListener { finish() }
        binding.recyclerTemplates.layoutManager = LinearLayoutManager(this)
        binding.recyclerTemplates.adapter = adapter
        binding.fabAdd.setOnClickListener { editTemplate(null) }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                templateRepository.templates.collect { templates ->
                    adapter.submitList(templates)
                    binding.emptyTemplates.isVisible = templates.isEmpty()
                }
            }
        }
    }

    private fun editTemplate(template: CommentTemplate?) {
        val dialogBinding = DialogCommentTemplateBinding.inflate(layoutInflater)
        dialogBinding.etTemplate.setText(template?.text.orEmpty())

        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(
                if (template == null) R.string.template_add else R.string.template_edit
            )
            .setView(dialogBinding.root)
            .setPositiveButton(R.string.template_save, null)
            .setNegativeButton(R.string.template_cancel, null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val text = dialogBinding.etTemplate.text?.toString().orEmpty()
                val saved = if (template == null) {
                    templateRepository.add(text) != null
                } else {
                    templateRepository.update(template.id, text)
                }
                if (!saved) {
                    dialogBinding.tilTemplate.error = getString(R.string.template_error_empty)
                    return@setOnClickListener
                }
                dialogBinding.tilTemplate.error = null
                dialog.dismiss()
            }
        }
        dialog.show()
        dialogBinding.etTemplate.setSelection(dialogBinding.etTemplate.text?.length ?: 0)
    }

    private fun confirmDelete(template: CommentTemplate) {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.template_delete_title)
            .setMessage(R.string.template_delete_message)
            .setPositiveButton(R.string.template_delete) { _, _ ->
                templateRepository.delete(template.id)
                if (settingsRepository.settings.value.selectedTemplateId == template.id) {
                    settingsRepository.setSelectedTemplateId(null)
                }
            }
            .setNegativeButton(R.string.template_cancel, null)
            .show()
    }

    private fun applyEdgeToEdgeInsets() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        ViewCompat.requestApplyInsets(binding.root)
    }
}
