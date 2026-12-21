package com.vickydevan.fbreelsassistant

import android.app.Application
import com.vickydevan.fbreelsassistant.data.CommentTemplateRepository
import com.vickydevan.fbreelsassistant.data.ReelHistoryStore
import com.vickydevan.fbreelsassistant.data.SettingsRepository
import com.vickydevan.fbreelsassistant.util.NotificationHelper

class FbReelsApplication : Application() {

    lateinit var settingsRepository: SettingsRepository
        private set
    lateinit var templateRepository: CommentTemplateRepository
        private set
    lateinit var reelHistoryStore: ReelHistoryStore
        private set

    override fun onCreate() {
        super.onCreate()
        settingsRepository = SettingsRepository(this)
        templateRepository = CommentTemplateRepository(this)
        reelHistoryStore = ReelHistoryStore(this)
        NotificationHelper.createChannels(this)
    }
}
