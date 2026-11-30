package com.example.model

object MonitorTarget {
    const val DEFAULT_URL =
        "https://eshop.vodafone.com.eg/en/lines/red/numbers?channelId=REDPlanAR&c_id=DACS0335&c_medium=PPC&c_name=REDPlanAR&c_source=Search&c_term=REDPlanAR&c_type=Anonymous"

    val AVAILABLE_INTERVALS_SECONDS = listOf(15, 30, 60, 180, 300, 900)
}

enum class ChangeDirection {
    BASELINE,
    INCREASED,
    DECREASED,
    UNCHANGED,
    ERROR,
}

data class CounterReading(
    val totalCount: Int,
    val rawCounterText: String,
    val extractionSource: String,
    val cssSelector: String,
    val pageUrl: String,
    val timestampMs: Long = System.currentTimeMillis(),
)

data class MonitorPreferences(
    val targetUrl: String = MonitorTarget.DEFAULT_URL,
    val intervalSeconds: Int = 60,
    val customCssSelector: String = "",
    val notifyOnIncrease: Boolean = true,
    val notifyOnDecrease: Boolean = false,
    val soundEnabled: Boolean = true,
    val vibrationEnabled: Boolean = true,
    val isMonitoringEnabled: Boolean = false,
    val lastKnownCount: Int? = null,
    val previousCount: Int? = null,
    val lastDelta: Int = 0,
    val lastDirection: ChangeDirection = ChangeDirection.UNCHANGED,
    val lastRawText: String = "",
    val lastExtractionSource: String = "",
    val lastCheckTimestampMs: Long? = null,
    val lastErrorMessage: String? = null,
    val totalChecksCount: Int = 0,
    val increaseAlertsCount: Int = 0,
    val decreaseEventsCount: Int = 0,
    val minObservedCount: Int? = null,
    val maxObservedCount: Int? = null,
)

data class LiveMonitorRuntimeState(
    val isServiceRunning: Boolean = false,
    val isCheckingNow: Boolean = false,
    val nextCheckTimestampMs: Long? = null,
)

sealed class FetchCounterResult {
    data class Success(val reading: CounterReading) : FetchCounterResult()
    data class Failure(val reason: String, val rawSnippet: String = "") : FetchCounterResult()
}
