package com.vickydevan.fbreelsassistant.data

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * JSON serialization for comment templates. Kept free of Android APIs so it can
 * be covered by JVM unit tests.
 */
object TemplateCodec {

    fun encode(templates: List<CommentTemplate>): String {
        val array = JSONArray()
        templates.forEach { template ->
            array.put(
                JSONObject()
                    .put(KEY_ID, template.id)
                    .put(KEY_TEXT, template.text)
            )
        }
        return array.toString()
    }

    fun decode(raw: String?): List<CommentTemplate> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val array = JSONArray(raw)
            val result = mutableListOf<CommentTemplate>()
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val id = item.optString(KEY_ID).trim()
                val text = item.optString(KEY_TEXT).trim()
                if (id.isNotEmpty() && text.isNotEmpty()) {
                    result += CommentTemplate(id = id, text = text)
                }
            }
            result.distinctBy { it.id }
        } catch (_: JSONException) {
            emptyList()
        }
    }

    private const val KEY_ID = "id"
    private const val KEY_TEXT = "text"
}
