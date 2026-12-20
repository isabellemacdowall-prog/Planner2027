package com.isabellemacdowall.habot

import android.app.Application

class HabotApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Notifier.ensureChannel(this)
        Scheduler.scheduleAll(this)
    }
}
