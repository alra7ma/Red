package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.ChangeDirection
import com.example.model.MonitorPreferences
import com.example.model.MonitorTarget
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.monitorDataStore: DataStore<Preferences> by
    preferencesDataStore(name = "red_monitor_prefs")

class SettingsDataStore(private val context: Context) {

    private object Keys {
        val TARGET_URL = stringPreferencesKey("target_url")
        val INTERVAL_SECONDS = intPreferencesKey("interval_seconds")
        val CUSTOM_CSS_SELECTOR = stringPreferencesKey("custom_css_selector")
        val NOTIFY_ON_INCREASE = booleanPreferencesKey("notify_on_increase")
        val NOTIFY_ON_DECREASE = booleanPreferencesKey("notify_on_decrease")
        val SOUND_ENABLED = booleanPreferencesKey("sound_enabled")
        val VIBRATION_ENABLED = booleanPreferencesKey("vibration_enabled")
        val MONITORING_ENABLED = booleanPreferencesKey("monitoring_enabled")
        val LAST_KNOWN_COUNT = intPreferencesKey("last_known_count")
        val PREVIOUS_COUNT = intPreferencesKey("previous_count")
        val LAST_DELTA = intPreferencesKey("last_delta")
        val LAST_DIRECTION = stringPreferencesKey("last_direction")
        val LAST_RAW_TEXT = stringPreferencesKey("last_raw_text")
        val LAST_SOURCE = stringPreferencesKey("last_source")
        val LAST_CHECK_MS = longPreferencesKey("last_check_ms")
        val LAST_ERROR = stringPreferencesKey("last_error")
        val TOTAL_CHECKS = intPreferencesKey("total_checks")
        val INCREASE_ALERTS = intPreferencesKey("increase_alerts")
        val DECREASE_EVENTS = intPreferencesKey("decrease_events")
        val MIN_OBSERVED = intPreferencesKey("min_observed")
        val MAX_OBSERVED = intPreferencesKey("max_observed")
    }

    val preferencesFlow: Flow<MonitorPreferences> =
        context.monitorDataStore.data.map { prefs ->
            MonitorPreferences(
                targetUrl = prefs[Keys.TARGET_URL] ?: MonitorTarget.DEFAULT_URL,
                intervalSeconds = prefs[Keys.INTERVAL_SECONDS] ?: 60,
                customCssSelector = prefs[Keys.CUSTOM_CSS_SELECTOR] ?: "",
                notifyOnIncrease = prefs[Keys.NOTIFY_ON_INCREASE] ?: true,
                notifyOnDecrease = prefs[Keys.NOTIFY_ON_DECREASE] ?: false,
                soundEnabled = prefs[Keys.SOUND_ENABLED] ?: true,
                vibrationEnabled = prefs[Keys.VIBRATION_ENABLED] ?: true,
                isMonitoringEnabled = prefs[Keys.MONITORING_ENABLED] ?: false,
                lastKnownCount = prefs[Keys.LAST_KNOWN_COUNT],
                previousCount = prefs[Keys.PREVIOUS_COUNT],
                lastDelta = prefs[Keys.LAST_DELTA] ?: 0,
                lastDirection = prefs[Keys.LAST_DIRECTION]?.let {
                    runCatching { ChangeDirection.valueOf(it) }.getOrNull()
                } ?: ChangeDirection.UNCHANGED,
                lastRawText = prefs[Keys.LAST_RAW_TEXT] ?: "",
                lastExtractionSource = prefs[Keys.LAST_SOURCE] ?: "",
                lastCheckTimestampMs = prefs[Keys.LAST_CHECK_MS],
                lastErrorMessage = prefs[Keys.LAST_ERROR],
                totalChecksCount = prefs[Keys.TOTAL_CHECKS] ?: 0,
                increaseAlertsCount = prefs[Keys.INCREASE_ALERTS] ?: 0,
                decreaseEventsCount = prefs[Keys.DECREASE_EVENTS] ?: 0,
                minObservedCount = prefs[Keys.MIN_OBSERVED],
                maxObservedCount = prefs[Keys.MAX_OBSERVED],
            )
        }

    suspend fun updateTargetUrl(url: String) {
        val clean = url.trim().ifEmpty { MonitorTarget.DEFAULT_URL }
        context.monitorDataStore.edit { it[Keys.TARGET_URL] = clean }
    }

    suspend fun updateIntervalSeconds(seconds: Int) {
        context.monitorDataStore.edit { it[Keys.INTERVAL_SECONDS] = seconds.coerceAtLeast(15) }
    }

    suspend fun updateCustomCssSelector(selector: String) {
        context.monitorDataStore.edit { it[Keys.CUSTOM_CSS_SELECTOR] = selector.trim() }
    }

    suspend fun setNotifyOnIncrease(enabled: Boolean) {
        context.monitorDataStore.edit { it[Keys.NOTIFY_ON_INCREASE] = enabled }
    }

    suspend fun setNotifyOnDecrease(enabled: Boolean) {
        context.monitorDataStore.edit { it[Keys.NOTIFY_ON_DECREASE] = enabled }
    }

    suspend fun setSoundEnabled(enabled: Boolean) {
        context.monitorDataStore.edit { it[Keys.SOUND_ENABLED] = enabled }
    }

    suspend fun setVibrationEnabled(enabled: Boolean) {
        context.monitorDataStore.edit { it[Keys.VIBRATION_ENABLED] = enabled }
    }

    suspend fun setMonitoringEnabled(enabled: Boolean) {
        context.monitorDataStore.edit { it[Keys.MONITORING_ENABLED] = enabled }
    }

    suspend fun recordCheckSuccess(
        newCount: Int,
        previousCount: Int?,
        delta: Int,
        direction: ChangeDirection,
        rawText: String,
        source: String,
        timestampMs: Long,
    ) {
        context.monitorDataStore.edit { prefs ->
            prefs[Keys.LAST_KNOWN_COUNT] = newCount
            if (previousCount != null) {
                prefs[Keys.PREVIOUS_COUNT] = previousCount
            }
            prefs[Keys.LAST_DELTA] = delta
            prefs[Keys.LAST_DIRECTION] = direction.name
            prefs[Keys.LAST_RAW_TEXT] = rawText
            prefs[Keys.LAST_SOURCE] = source
            prefs[Keys.LAST_CHECK_MS] = timestampMs
            prefs.remove(Keys.LAST_ERROR)
            prefs[Keys.TOTAL_CHECKS] = (prefs[Keys.TOTAL_CHECKS] ?: 0) + 1
            if (direction == ChangeDirection.INCREASED) {
                prefs[Keys.INCREASE_ALERTS] = (prefs[Keys.INCREASE_ALERTS] ?: 0) + 1
            } else if (direction == ChangeDirection.DECREASED) {
                prefs[Keys.DECREASE_EVENTS] = (prefs[Keys.DECREASE_EVENTS] ?: 0) + 1
            }
            val currentMin = prefs[Keys.MIN_OBSERVED]
            if (currentMin == null || newCount < currentMin) {
                prefs[Keys.MIN_OBSERVED] = newCount
            }
            val currentMax = prefs[Keys.MAX_OBSERVED]
            if (currentMax == null || newCount > currentMax) {
                prefs[Keys.MAX_OBSERVED] = newCount
            }
        }
    }

    suspend fun recordCheckFailure(errorMessage: String, timestampMs: Long) {
        context.monitorDataStore.edit { prefs ->
            prefs[Keys.LAST_CHECK_MS] = timestampMs
            prefs[Keys.LAST_ERROR] = errorMessage
            prefs[Keys.TOTAL_CHECKS] = (prefs[Keys.TOTAL_CHECKS] ?: 0) + 1
        }
    }

    suspend fun resetStats() {
        context.monitorDataStore.edit { prefs ->
            prefs.remove(Keys.LAST_KNOWN_COUNT)
            prefs.remove(Keys.PREVIOUS_COUNT)
            prefs.remove(Keys.LAST_DELTA)
            prefs.remove(Keys.LAST_DIRECTION)
            prefs.remove(Keys.LAST_RAW_TEXT)
            prefs.remove(Keys.LAST_SOURCE)
            prefs.remove(Keys.LAST_CHECK_MS)
            prefs.remove(Keys.LAST_ERROR)
            prefs[Keys.TOTAL_CHECKS] = 0
            prefs[Keys.INCREASE_ALERTS] = 0
            prefs[Keys.DECREASE_EVENTS] = 0
            prefs.remove(Keys.MIN_OBSERVED)
            prefs.remove(Keys.MAX_OBSERVED)
        }
    }
}
