package com.vickydevan.fbreelsassistant.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Persists [AppSettings] in SharedPreferences and exposes them as a [StateFlow]. */
class SettingsRepository(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    fun update(transform: (AppSettings) -> AppSettings) {
        val next = transform(_settings.value).normalized()
        persist(next)
        _settings.value = next
    }

    fun setSelectedTemplateId(templateId: String?) =
        update { it.copy(selectedTemplateId = templateId) }

    fun setSelectedImageUri(uri: String?) =
        update { it.copy(selectedImageUri = uri) }

    private fun load(): AppSettings = AppSettings(
        autoScrollEnabled = prefs.getBoolean(KEY_AUTO_SCROLL, true),
        scrollIntervalSeconds = prefs.getInt(KEY_SCROLL_INTERVAL, 8),
        autoLikeEnabled = prefs.getBoolean(KEY_AUTO_LIKE, true),
        commentsEnabled = prefs.getBoolean(KEY_COMMENTS_ENABLED, false),
        commentDelaySeconds = prefs.getInt(KEY_COMMENT_DELAY, 5),
        commentMode = CommentMode.fromStorage(prefs.getString(KEY_COMMENT_MODE, null)),
        selectedTemplateId = prefs.getString(KEY_SELECTED_TEMPLATE, null),
        selectedImageUri = prefs.getString(KEY_SELECTED_IMAGE, null),
    ).normalized()

    private fun persist(settings: AppSettings) {
        prefs.edit()
            .putBoolean(KEY_AUTO_SCROLL, settings.autoScrollEnabled)
            .putInt(KEY_SCROLL_INTERVAL, settings.scrollIntervalSeconds)
            .putBoolean(KEY_AUTO_LIKE, settings.autoLikeEnabled)
            .putBoolean(KEY_COMMENTS_ENABLED, settings.commentsEnabled)
            .putInt(KEY_COMMENT_DELAY, settings.commentDelaySeconds)
            .putString(KEY_COMMENT_MODE, settings.commentMode.storageValue)
            .putString(KEY_SELECTED_TEMPLATE, settings.selectedTemplateId)
            .putString(KEY_SELECTED_IMAGE, settings.selectedImageUri)
            .apply()
    }

    private companion object {
        const val PREFS_NAME = "fb_reels_settings"
        const val KEY_AUTO_SCROLL = "auto_scroll_enabled"
        const val KEY_SCROLL_INTERVAL = "scroll_interval_seconds"
        const val KEY_AUTO_LIKE = "auto_like_enabled"
        const val KEY_COMMENTS_ENABLED = "comments_enabled"
        const val KEY_COMMENT_DELAY = "comment_delay_seconds"
        const val KEY_COMMENT_MODE = "comment_mode"
        const val KEY_SELECTED_TEMPLATE = "selected_template_id"
        const val KEY_SELECTED_IMAGE = "selected_image_uri"
    }
}
