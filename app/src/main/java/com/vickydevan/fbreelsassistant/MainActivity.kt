package com.vickydevan.fbreelsassistant

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.vickydevan.fbreelsassistant.accessibility.AccessibilityUtils
import com.vickydevan.fbreelsassistant.automation.AutomationController
import com.vickydevan.fbreelsassistant.automation.AutomationLog
import com.vickydevan.fbreelsassistant.automation.AutomationStats
import com.vickydevan.fbreelsassistant.automation.AutomationStatus
import com.vickydevan.fbreelsassistant.data.AppSettings
import com.vickydevan.fbreelsassistant.data.CommentMode
import com.vickydevan.fbreelsassistant.data.CommentTemplate
import com.vickydevan.fbreelsassistant.data.CommentTemplateRepository
import com.vickydevan.fbreelsassistant.data.SettingsRepository
import com.vickydevan.fbreelsassistant.databinding.ActivityMainBinding
import com.vickydevan.fbreelsassistant.ui.TemplateManagerActivity
import com.vickydevan.fbreelsassistant.util.ImageUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var settingsRepository: SettingsRepository
    private lateinit var templateRepository: CommentTemplateRepository

    private var serviceEnabled = false
    private var bindingSettings = false
    private var templates: List<CommentTemplate> = emptyList()
    private var previewUri: String? = null

    private val commentModes = listOf(CommentMode.AUTO, CommentMode.CONFIRM, CommentMode.MANUAL)

    private val pickImage = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        try {
            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        } catch (_: SecurityException) {
            // Some providers do not offer persistable grants; the preview still works
            // for the lifetime of the grant.
        }
        settingsRepository.setSelectedImageUri(uri.toString())
        toast(R.string.image_selected)
    }

    private val requestMediaPermissions =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
            if (grants.values.any { it }) {
                selectFirstGalleryImage()
            } else {
                toast(R.string.media_permission_required)
            }
        }

    private val requestNotificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) toast(R.string.notification_permission_hint)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        applyEdgeToEdgeInsets()

        val app = application as FbReelsApplication
        settingsRepository = app.settingsRepository
        templateRepository = app.templateRepository

        setupControls()
        observeState()
        refreshAccessibilityStatus()
    }

    override fun onResume() {
        super.onResume()
        refreshAccessibilityStatus()
    }

    // ------------------------------------------------------------------ setup

    private fun setupControls() {
        binding.btnOpenAccessibility.setOnClickListener {
            AccessibilityUtils.openAccessibilitySettings(this)
        }
        binding.btnStart.setOnClickListener { startAutomation() }
        binding.btnPause.setOnClickListener { AutomationController.pause() }
        binding.btnStop.setOnClickListener { AutomationController.stop() }
        binding.btnResetStats.setOnClickListener { AutomationController.resetStats() }
        binding.btnClearLog.setOnClickListener { AutomationLog.clear() }

        binding.switchAutoScroll.setOnCheckedChangeListener { _, checked ->
            if (!bindingSettings) {
                settingsRepository.update { it.copy(autoScrollEnabled = checked) }
            }
        }
        binding.sliderScrollInterval.addOnChangeListener { _, value, fromUser ->
            if (fromUser && !bindingSettings) {
                binding.tvScrollIntervalValue.text =
                    getString(R.string.interval_value, value.toInt())
                settingsRepository.update { it.copy(scrollIntervalSeconds = value.toInt()) }
            }
        }

        binding.switchAutoLike.setOnCheckedChangeListener { _, checked ->
            if (!bindingSettings) {
                settingsRepository.update { it.copy(autoLikeEnabled = checked) }
            }
        }

        binding.switchComments.setOnCheckedChangeListener { _, checked ->
            if (bindingSettings) return@setOnCheckedChangeListener
            settingsRepository.update { it.copy(commentsEnabled = checked) }
            if (checked && settingsRepository.settings.value.commentMode == CommentMode.CONFIRM) {
                ensureNotificationPermission()
            }
        }
        binding.sliderCommentDelay.addOnChangeListener { _, value, fromUser ->
            if (fromUser && !bindingSettings) {
                binding.tvCommentDelayValue.text =
                    getString(R.string.comment_delay_value, value.toInt())
                settingsRepository.update { it.copy(commentDelaySeconds = value.toInt()) }
            }
        }

        binding.actCommentMode.setAdapter(
            ArrayAdapter(
                this,
                android.R.layout.simple_list_item_1,
                listOf(
                    getString(R.string.mode_auto),
                    getString(R.string.mode_confirm),
                    getString(R.string.mode_manual),
                ),
            )
        )
        binding.actCommentMode.setOnItemClickListener { _, _, position, _ ->
            if (bindingSettings) return@setOnItemClickListener
            val mode = commentModes.getOrNull(position) ?: return@setOnItemClickListener
            settingsRepository.update { it.copy(commentMode = mode) }
            if (mode == CommentMode.CONFIRM) ensureNotificationPermission()
        }

        binding.actTemplate.setOnItemClickListener { _, _, position, _ ->
            if (bindingSettings) return@setOnItemClickListener
            templates.getOrNull(position)?.let { settingsRepository.setSelectedTemplateId(it.id) }
        }

        binding.btnManageTemplates.setOnClickListener {
            startActivity(Intent(this, TemplateManagerActivity::class.java))
        }

        binding.btnPickImage.setOnClickListener { pickImage.launch(arrayOf("image/*")) }
        binding.btnFirstImage.setOnClickListener { requestFirstGalleryImage() }
        binding.btnRemoveImage.setOnClickListener { settingsRepository.setSelectedImageUri(null) }
    }

    private fun observeState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { settingsRepository.settings.collect { renderSettings(it) } }
                launch { templateRepository.templates.collect { renderTemplates(it) } }
                launch { AutomationController.status.collect { renderStatus(it) } }
                launch { AutomationController.stats.collect { renderStats(it) } }
                launch { AutomationLog.lines.collect { renderLog(it) } }
            }
        }
    }

    // ------------------------------------------------------------------ START

    private fun startAutomation() {
        if (!serviceEnabled) {
            AutomationLog.warn("Layanan aksesibilitas belum terdeteksi aktif")
            showAccessibilityRequiredDialog()
            return
        }
        val settings = settingsRepository.settings.value
        if (!settings.hasAnyAutomationEnabled()) {
            AutomationLog.warn("Tidak ada fitur otomatis yang aktif")
            toast(R.string.enable_one_feature)
            return
        }
        if (settings.commentsEnabled && settings.commentMode == CommentMode.CONFIRM) {
            ensureNotificationPermission()
        }
        AutomationLog.info("MULAI ditekan")
        AutomationController.start()
    }

    private fun showAccessibilityRequiredDialog() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.accessibility_required_title)
            .setMessage(R.string.accessibility_required_message)
            .setPositiveButton(R.string.dialog_open_settings) { _, _ ->
                AccessibilityUtils.openAccessibilitySettings(this)
            }
            .setNegativeButton(R.string.dialog_cancel, null)
            .show()
    }

    private fun ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        requestNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    // ----------------------------------------------------------------- images

    private fun requestFirstGalleryImage() {
        val permissions = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
            )
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU ->
                arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
            else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        val alreadyGranted = permissions.any {
            ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
        }
        if (alreadyGranted) {
            selectFirstGalleryImage()
        } else {
            requestMediaPermissions.launch(permissions)
        }
    }

    private fun selectFirstGalleryImage() {
        val uri = ImageUtils.queryFirstGalleryImage(this)
        if (uri == null) {
            toast(R.string.no_gallery_image)
            return
        }
        settingsRepository.setSelectedImageUri(uri.toString())
        toast(R.string.first_image_selected)
    }

    private fun renderImage(uriString: String?) {
        if (previewUri == uriString) return
        previewUri = uriString

        if (uriString == null) {
            binding.ivImagePreview.setImageDrawable(null)
            binding.tvImageEmpty.setText(R.string.image_empty)
            binding.tvImageEmpty.visibility = View.VISIBLE
            binding.btnRemoveImage.isEnabled = false
            return
        }

        binding.tvImageEmpty.visibility = View.GONE
        binding.btnRemoveImage.isEnabled = true
        val uri = Uri.parse(uriString)
        lifecycleScope.launch {
            val bitmap = withContext(Dispatchers.IO) {
                ImageUtils.loadPreview(this@MainActivity, uri)
            }
            if (previewUri != uriString) return@launch
            if (bitmap == null) {
                binding.ivImagePreview.setImageDrawable(null)
                binding.tvImageEmpty.setText(R.string.image_load_failed)
                binding.tvImageEmpty.visibility = View.VISIBLE
            } else {
                binding.ivImagePreview.setImageBitmap(bitmap)
                binding.tvImageEmpty.visibility = View.GONE
            }
        }
    }

    // ----------------------------------------------------------------- render

    private fun renderSettings(settings: AppSettings) {
        bindingSettings = true
        binding.switchAutoScroll.isChecked = settings.autoScrollEnabled
        binding.sliderScrollInterval.value = settings.scrollIntervalSeconds.toFloat()
        binding.tvScrollIntervalValue.text =
            getString(R.string.interval_value, settings.scrollIntervalSeconds)
        binding.switchAutoLike.isChecked = settings.autoLikeEnabled
        binding.switchComments.isChecked = settings.commentsEnabled
        binding.sliderCommentDelay.value = settings.commentDelaySeconds.toFloat()
        binding.tvCommentDelayValue.text =
            getString(R.string.comment_delay_value, settings.commentDelaySeconds)
        binding.actCommentMode.setText(modeLabel(settings.commentMode), false)

        val selectedTemplate = templates.firstOrNull { it.id == settings.selectedTemplateId }
        binding.actTemplate.setText(
            selectedTemplate?.singleLine() ?: getString(R.string.template_none_selected),
            false,
        )
        bindingSettings = false

        renderImage(settings.selectedImageUri)
    }

    private fun renderTemplates(list: List<CommentTemplate>) {
        templates = list
        binding.actTemplate.setAdapter(
            ArrayAdapter(
                this,
                android.R.layout.simple_list_item_1,
                list.map { it.singleLine() },
            )
        )
        val selected = list.firstOrNull {
            it.id == settingsRepository.settings.value.selectedTemplateId
        }
        bindingSettings = true
        binding.actTemplate.setText(
            selected?.singleLine() ?: getString(R.string.template_none_selected),
            false,
        )
        bindingSettings = false
    }

    private fun renderStatus(status: AutomationStatus) {
        val labelRes = when (status) {
            AutomationStatus.IDLE -> R.string.status_idle
            AutomationStatus.RUNNING -> R.string.status_running
            AutomationStatus.PAUSED -> R.string.status_paused
        }
        val colorRes = when (status) {
            AutomationStatus.IDLE -> R.color.text_secondary
            AutomationStatus.RUNNING -> R.color.success
            AutomationStatus.PAUSED -> R.color.warning
        }
        binding.tvAutomationStatus.setText(labelRes)
        binding.tvAutomationStatus.setTextColor(ContextCompat.getColor(this, colorRes))

        binding.btnStart.isEnabled = status != AutomationStatus.RUNNING
        binding.btnPause.isEnabled = status == AutomationStatus.RUNNING
        binding.btnStop.isEnabled = status != AutomationStatus.IDLE
        binding.btnStart.setText(
            if (status == AutomationStatus.PAUSED) R.string.action_resume else R.string.action_start
        )
    }

    private fun renderStats(stats: AutomationStats) {
        binding.tvStatReels.text = String.format(Locale.getDefault(), "%d", stats.reelsProcessed)
        binding.tvStatLikes.text = String.format(Locale.getDefault(), "%d", stats.likesGiven)
        binding.tvStatComments.text = String.format(Locale.getDefault(), "%d", stats.commentsSent)
    }

    private fun renderLog(lines: List<String>) {
        binding.tvLog.text = if (lines.isEmpty()) {
            getString(R.string.log_empty)
        } else {
            lines.takeLast(8).joinToString("\n")
        }
    }

    private fun refreshAccessibilityStatus() {
        serviceEnabled = AccessibilityUtils.isServiceEnabled(this)
        binding.tvAccessibilityStatus.setText(
            if (serviceEnabled) R.string.accessibility_active else R.string.accessibility_inactive
        )
        binding.tvAccessibilityStatus.setTextColor(
            ContextCompat.getColor(
                this,
                if (serviceEnabled) R.color.success else R.color.danger,
            )
        )
        if (!serviceEnabled && AutomationController.status.value != AutomationStatus.IDLE) {
            AutomationController.stop()
        }
        renderStatus(AutomationController.status.value)
    }

    // ---------------------------------------------------------------- helpers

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

    private fun modeLabel(mode: CommentMode): String = getString(
        when (mode) {
            CommentMode.AUTO -> R.string.mode_auto
            CommentMode.CONFIRM -> R.string.mode_confirm
            CommentMode.MANUAL -> R.string.mode_manual
        }
    )

    private fun CommentTemplate.singleLine(): String =
        text.replace(Regex("\\s+"), " ").take(80)

    private fun toast(resId: Int) {
        Toast.makeText(this, resId, Toast.LENGTH_SHORT).show()
    }
}
