package com.sequrin.cunner

import android.app.Application

class CunnerApp : Application() {
    lateinit var store: Store
    override fun onCreate() {
        super.onCreate()
        store = Store(this)
        Reminders.schedule(this, store.remindersOn)
    }
}
