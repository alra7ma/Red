package com.example

import android.app.Application
import android.content.Context
import com.example.data.MonitorRepository
import com.example.data.local.AppDatabase
import com.example.data.local.SettingsDataStore
import com.example.data.web.WebViewCounterFetcher
import com.example.notifications.NotificationHelper

class AppContainer(context: Context) {
    private val database: AppDatabase = AppDatabase.build(context)
    private val settingsDataStore = SettingsDataStore(context)
    val notificationHelper = NotificationHelper(context)
    private val counterFetcher = WebViewCounterFetcher(context)

    val repository = MonitorRepository(
        snapshotDao = database.monitorSnapshotDao(),
        settingsStore = settingsDataStore,
        counterFetcher = counterFetcher,
        notificationHelper = notificationHelper,
    )
}

class RedCounterApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.notificationHelper.createChannels()
    }
}
