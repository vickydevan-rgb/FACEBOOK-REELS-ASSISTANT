package com.vickydevan.fbreelsassistant.data

import android.content.Context
import com.vickydevan.fbreelsassistant.automation.ReelHistoryCodec

/** Persists the bounded Reel history so duplicates are avoided across restarts. */
class ReelHistoryStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): List<Set<String>> =
        ReelHistoryCodec.decode(prefs.getString(KEY_HISTORY, null))

    fun save(signatures: List<Set<String>>) {
        prefs.edit().putString(KEY_HISTORY, ReelHistoryCodec.encode(signatures)).apply()
    }

    fun clear() {
        prefs.edit().remove(KEY_HISTORY).apply()
    }

    private companion object {
        const val PREFS_NAME = "fb_reels_history"
        const val KEY_HISTORY = "reel_history"
    }
}
