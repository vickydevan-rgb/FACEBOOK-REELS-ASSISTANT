package com.vickydevan.fbreelsassistant.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/** CRUD store for reusable comment templates. */
class CommentTemplateRepository(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _templates = MutableStateFlow(
        TemplateCodec.decode(prefs.getString(KEY_TEMPLATES, null))
    )
    val templates: StateFlow<List<CommentTemplate>> = _templates.asStateFlow()

    fun add(text: String): CommentTemplate? {
        val clean = sanitize(text) ?: return null
        val template = CommentTemplate(id = UUID.randomUUID().toString(), text = clean)
        save(_templates.value + template)
        return template
    }

    fun update(id: String, text: String): Boolean {
        val clean = sanitize(text) ?: return false
        val current = _templates.value
        if (current.none { it.id == id }) return false
        save(current.map { if (it.id == id) it.copy(text = clean) else it })
        return true
    }

    fun delete(id: String) {
        save(_templates.value.filterNot { it.id == id })
    }

    fun find(id: String?): CommentTemplate? =
        _templates.value.firstOrNull { it.id == id }

    private fun sanitize(text: String): String? =
        text.trim().take(MAX_LENGTH).takeIf { it.isNotEmpty() }

    private fun save(templates: List<CommentTemplate>) {
        prefs.edit().putString(KEY_TEMPLATES, TemplateCodec.encode(templates)).apply()
        _templates.value = templates
    }

    private companion object {
        const val PREFS_NAME = "fb_reels_templates"
        const val KEY_TEMPLATES = "templates_json"
        const val MAX_LENGTH = 1000
    }
}
