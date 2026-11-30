package com.example.data

import com.example.data.local.MonitorSnapshotDao
import com.example.data.local.MonitorSnapshotEntity
import com.example.data.local.SettingsDataStore
import com.example.data.web.CounterFetcher
import com.example.model.ChangeDirection
import com.example.model.FetchCounterResult
import com.example.model.LiveMonitorRuntimeState
import com.example.model.MonitorPreferences
import com.example.notifications.NotificationHelper
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class CheckOutcome(
    val direction: ChangeDirection,
    val currentCount: Int?,
    val previousCount: Int?,
    val delta: Int,
    val rawText: String,
    val errorMessage: String? = null,
)

class MonitorRepository(
    private val snapshotDao: MonitorSnapshotDao,
    private val settingsStore: SettingsDataStore,
    private val counterFetcher: CounterFetcher,
    private val notificationHelper: NotificationHelper,
) {
    private val checkMutex = Mutex()

    private val _runtimeState = MutableStateFlow(LiveMonitorRuntimeState())
    val runtimeState: StateFlow<LiveMonitorRuntimeState> = _runtimeState.asStateFlow()

    val preferencesFlow: Flow<MonitorPreferences> = settingsStore.preferencesFlow
    val snapshotsFlow: Flow<List<MonitorSnapshotEntity>> = snapshotDao.observeRecentSnapshots()
    val chartSeriesFlow: Flow<List<MonitorSnapshotEntity>> = snapshotDao.observeChartSeries()

    fun setServiceRunning(running: Boolean, nextCheckTimestampMs: Long? = null) {
        _runtimeState.update {
            it.copy(
                isServiceRunning = running,
                nextCheckTimestampMs = if (running) nextCheckTimestampMs else null,
            )
        }
    }

    fun updateNextCheckTimestamp(nextCheckTimestampMs: Long?) {
        _runtimeState.update { it.copy(nextCheckTimestampMs = nextCheckTimestampMs) }
    }

    /**
     * Fetches the counter below the numbers on the target webpage, compares with the previous
     * stored reading, logs changes in Room, and dispatches an immediate notification on increase.
     */
    suspend fun performCounterCheck(): CheckOutcome = checkMutex.withLock {
        val prefs = settingsStore.preferencesFlow.first()
        _runtimeState.update { it.copy(isCheckingNow = true) }

        try {
            when (val fetchResult = counterFetcher.fetchCounter(prefs.targetUrl, prefs.customCssSelector)) {
                is FetchCounterResult.Success -> {
                    val reading = fetchResult.reading
                    val prev = prefs.lastKnownCount
                    val direction = when {
                        prev == null -> ChangeDirection.BASELINE
                        reading.totalCount > prev -> ChangeDirection.INCREASED
                        reading.totalCount < prev -> ChangeDirection.DECREASED
                        else -> ChangeDirection.UNCHANGED
                    }
                    val delta = if (prev != null) reading.totalCount - prev else 0

                    settingsStore.recordCheckSuccess(
                        newCount = reading.totalCount,
                        previousCount = prev,
                        delta = delta,
                        direction = direction,
                        rawText = reading.rawCounterText,
                        source = reading.extractionSource,
                        timestampMs = reading.timestampMs,
                    )

                    // Record baseline and every increase/decrease event in Room history
                    if (direction != ChangeDirection.UNCHANGED) {
                        snapshotDao.insertSnapshot(
                            MonitorSnapshotEntity(
                                timestampMs = reading.timestampMs,
                                previousCount = prev,
                                currentCount = reading.totalCount,
                                delta = delta,
                                direction = direction,
                                rawCounterText = reading.rawCounterText,
                                extractionSource = reading.extractionSource,
                            )
                        )
                    }

                    // Immediate alert on counter increase
                    if (direction == ChangeDirection.INCREASED && prev != null && prefs.notifyOnIncrease) {
                        notificationHelper.showIncreaseAlert(
                            previousCount = prev,
                            newCount = reading.totalCount,
                            rawText = reading.rawCounterText,
                            targetUrl = prefs.targetUrl,
                            soundEnabled = prefs.soundEnabled,
                            vibrationEnabled = prefs.vibrationEnabled,
                        )
                    } else if (direction == ChangeDirection.DECREASED && prev != null && prefs.notifyOnDecrease) {
                        notificationHelper.showDecreaseNotice(
                            previousCount = prev,
                            newCount = reading.totalCount,
                            rawText = reading.rawCounterText,
                        )
                    }

                    CheckOutcome(
                        direction = direction,
                        currentCount = reading.totalCount,
                        previousCount = prev,
                        delta = delta,
                        rawText = reading.rawCounterText,
                    )
                }

                is FetchCounterResult.Failure -> {
                    val now = System.currentTimeMillis()
                    settingsStore.recordCheckFailure(fetchResult.reason, now)
                    snapshotDao.insertSnapshot(
                        MonitorSnapshotEntity(
                            timestampMs = now,
                            previousCount = prefs.lastKnownCount,
                            currentCount = null,
                            delta = 0,
                            direction = ChangeDirection.ERROR,
                            rawCounterText = fetchResult.rawSnippet,
                            extractionSource = "WEBVIEW",
                            errorMessage = fetchResult.reason,
                        )
                    )
                    CheckOutcome(
                        direction = ChangeDirection.ERROR,
                        currentCount = prefs.lastKnownCount,
                        previousCount = prefs.lastKnownCount,
                        delta = 0,
                        rawText = "",
                        errorMessage = fetchResult.reason,
                    )
                }
            }
        } finally {
            _runtimeState.update { it.copy(isCheckingNow = false) }
        }
    }

    /**
     * Records a reading directly obtained from the visible Live WebView tab so both tabs stay synced.
     */
    suspend fun recordLivePageReading(
        totalCount: Int,
        rawText: String,
        source: String,
    ) = checkMutex.withLock {
        val prefs = settingsStore.preferencesFlow.first()
        val prev = prefs.lastKnownCount
        val direction = when {
            prev == null -> ChangeDirection.BASELINE
            totalCount > prev -> ChangeDirection.INCREASED
            totalCount < prev -> ChangeDirection.DECREASED
            else -> ChangeDirection.UNCHANGED
        }
        val delta = if (prev != null) totalCount - prev else 0
        val now = System.currentTimeMillis()

        settingsStore.recordCheckSuccess(
            newCount = totalCount,
            previousCount = prev,
            delta = delta,
            direction = direction,
            rawText = rawText,
            source = source,
            timestampMs = now,
        )

        if (direction != ChangeDirection.UNCHANGED) {
            snapshotDao.insertSnapshot(
                MonitorSnapshotEntity(
                    timestampMs = now,
                    previousCount = prev,
                    currentCount = totalCount,
                    delta = delta,
                    direction = direction,
                    rawCounterText = rawText,
                    extractionSource = source,
                )
            )
        }

        if (direction == ChangeDirection.INCREASED && prev != null && prefs.notifyOnIncrease) {
            notificationHelper.showIncreaseAlert(
                previousCount = prev,
                newCount = totalCount,
                rawText = rawText,
                targetUrl = prefs.targetUrl,
                soundEnabled = prefs.soundEnabled,
                vibrationEnabled = prefs.vibrationEnabled,
            )
        }
    }

    suspend fun triggerTestIncreaseAlert() {
        val prefs = settingsStore.preferencesFlow.first()
        val base = prefs.lastKnownCount ?: 120
        notificationHelper.showIncreaseAlert(
            previousCount = base,
            newCount = base + 3,
            rawText = "Showing 1 - 12 of ${base + 3}",
            targetUrl = prefs.targetUrl,
            soundEnabled = prefs.soundEnabled,
            vibrationEnabled = prefs.vibrationEnabled,
            isTest = true,
        )
    }

    suspend fun setMonitoringEnabled(enabled: Boolean) = settingsStore.setMonitoringEnabled(enabled)
    suspend fun updateTargetUrl(url: String) = settingsStore.updateTargetUrl(url)
    suspend fun updateIntervalSeconds(seconds: Int) = settingsStore.updateIntervalSeconds(seconds)
    suspend fun updateCustomCssSelector(selector: String) = settingsStore.updateCustomCssSelector(selector)
    suspend fun setNotifyOnIncrease(enabled: Boolean) = settingsStore.setNotifyOnIncrease(enabled)
    suspend fun setNotifyOnDecrease(enabled: Boolean) = settingsStore.setNotifyOnDecrease(enabled)
    suspend fun setSoundEnabled(enabled: Boolean) = settingsStore.setSoundEnabled(enabled)
    suspend fun setVibrationEnabled(enabled: Boolean) = settingsStore.setVibrationEnabled(enabled)

    suspend fun clearHistory() {
        snapshotDao.clearAll()
        settingsStore.resetStats()
    }
}
