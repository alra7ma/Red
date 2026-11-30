package com.example.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import com.example.RedCounterApp
import com.example.data.MonitorRepository
import com.example.notifications.NotificationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class RedMonitorService : Service() {

    companion object {
        const val ACTION_START = "com.example.action.START_MONITOR"
        const val ACTION_STOP = "com.example.action.STOP_MONITOR"
        const val ACTION_CHECK_NOW = "com.example.action.CHECK_NOW"

        fun start(context: Context) {
            val intent = Intent(context, RedMonitorService::class.java).apply {
                action = ACTION_START
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, RedMonitorService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }

        fun triggerImmediateCheck(context: Context) {
            val intent = Intent(context, RedMonitorService::class.java).apply {
                action = ACTION_CHECK_NOW
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var monitorLoopJob: Job? = null

    private lateinit var repository: MonitorRepository
    private lateinit var notificationHelper: NotificationHelper

    override fun onCreate() {
        super.onCreate()
        val app = application as RedCounterApp
        repository = app.container.repository
        notificationHelper = app.container.notificationHelper
        notificationHelper.createChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopMonitoring()
                return START_NOT_STICKY
            }
            ACTION_CHECK_NOW -> {
                ensureForegroundStarted()
                if (monitorLoopJob?.isActive == true) {
                    serviceScope.launch {
                        runSingleCycleAndRefreshNotification()
                    }
                } else {
                    startMonitoringLoop()
                }
            }
            else -> {
                ensureForegroundStarted()
                startMonitoringLoop()
            }
        }
        return START_STICKY
    }

    private fun ensureForegroundStarted() {
        val notification = notificationHelper.buildServiceStatusNotification(
            currentCount = null,
            lastCheckMs = null,
            intervalSeconds = 60,
            isCheckingNow = true,
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NotificationHelper.STATUS_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            startForeground(NotificationHelper.STATUS_NOTIFICATION_ID, notification)
        }
    }

    private fun startMonitoringLoop() {
        if (monitorLoopJob?.isActive == true) return
        repository.setServiceRunning(true)

        monitorLoopJob = serviceScope.launch {
            repository.setMonitoringEnabled(true)
            while (true) {
                runSingleCycleAndRefreshNotification()
                val prefs = repository.preferencesFlow.first()
                val delayMs = prefs.intervalSeconds.coerceAtLeast(15) * 1000L
                val nextCheckAt = System.currentTimeMillis() + delayMs
                repository.updateNextCheckTimestamp(nextCheckAt)
                delay(delayMs)
            }
        }
    }

    private suspend fun runSingleCycleAndRefreshNotification() {
        val prePrefs = repository.preferencesFlow.first()
        notificationHelper.updateServiceStatusNotification(
            currentCount = prePrefs.lastKnownCount,
            lastCheckMs = prePrefs.lastCheckTimestampMs,
            intervalSeconds = prePrefs.intervalSeconds,
            isCheckingNow = true,
        )

        repository.performCounterCheck()

        val postPrefs = repository.preferencesFlow.first()
        notificationHelper.updateServiceStatusNotification(
            currentCount = postPrefs.lastKnownCount,
            lastCheckMs = postPrefs.lastCheckTimestampMs,
            intervalSeconds = postPrefs.intervalSeconds,
            isCheckingNow = false,
        )
    }

    private fun stopMonitoring() {
        monitorLoopJob?.cancel()
        monitorLoopJob = null
        serviceScope.launch {
            repository.setMonitoringEnabled(false)
            repository.setServiceRunning(false)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    override fun onDestroy() {
        monitorLoopJob?.cancel()
        repository.setServiceRunning(false)
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
