package com.streakkeeper.app

import android.app.Application

class StreakApp : Application() {
    lateinit var store: PrefsStore
        private set
    lateinit var engine: AutomationEngine
        private set
    lateinit var controller: StreakController
        private set

    override fun onCreate() {
        super.onCreate()
        Notifications.ensureChannels(this)
        store = PrefsStore(this)
        engine = AutomationEngine(this)
        controller = StreakController(this)
    }
}
