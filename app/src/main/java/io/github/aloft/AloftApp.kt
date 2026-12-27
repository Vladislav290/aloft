package io.github.aloft

import android.app.Application

class AloftApp : Application() {
    override fun onCreate() {
        super.onCreate()
        RefreshWorker.schedule(this)
    }
}
