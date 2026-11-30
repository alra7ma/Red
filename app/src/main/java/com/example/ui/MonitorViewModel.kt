package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.RedCounterApp
import com.example.data.CheckOutcome
import com.example.data.MonitorRepository
import com.example.data.local.MonitorSnapshotEntity
import com.example.data.parser.CounterTextParser
import com.example.model.ChangeDirection
import com.example.model.LiveMonitorRuntimeState
import com.example.model.MonitorPreferences
import com.example.model.MonitorTarget
import com.example.service.RedMonitorService
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class MonitorUiState(
    val prefs: MonitorPreferences = MonitorPreferences(),
    val runtime: LiveMonitorRuntimeState = LiveMonitorRuntimeState(),
    val history: List<MonitorSnapshotEntity> = emptyList(),
    val chartPoints: List<MonitorSnapshotEntity> = emptyList(),
)

class MonitorViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as RedCounterApp
    private val repository: MonitorRepository = app.container.repository

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages = _messages.asSharedFlow()

    val uiState: StateFlow<MonitorUiState> = combine(
        repository.preferencesFlow,
        repository.runtimeState,
        repository.snapshotsFlow,
        repository.chartSeriesFlow,
    ) { prefs, runtime, history, chart ->
        MonitorUiState(
            prefs = prefs,
            runtime = runtime,
            history = history,
            chartPoints = chart,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = MonitorUiState(),
    )

    fun startMonitoring() {
        RedMonitorService.start(app)
        _messages.tryEmit("تم تفعيل المراقبة المستمرة في الخلفية")
    }

    fun stopMonitoring() {
        RedMonitorService.stop(app)
        _messages.tryEmit("تم إيقاف المراقبة")
    }

    fun checkNow() {
        if (uiState.value.runtime.isServiceRunning) {
            RedMonitorService.triggerImmediateCheck(app)
            _messages.tryEmit("جاري فحص العداد الآن…")
        } else {
            viewModelScope.launch {
                val outcome = repository.performCounterCheck()
                emitOutcomeMessage(outcome)
            }
        }
    }

    private fun emitOutcomeMessage(outcome: CheckOutcome) {
        val msg = when (outcome.direction) {
            ChangeDirection.BASELINE ->
                "تم تسجيل أول قراءة مرجعية للعداد: ${outcome.currentCount}"
            ChangeDirection.INCREASED ->
                "تنبيه! ارتفع العداد من ${outcome.previousCount} إلى ${outcome.currentCount} (+${outcome.delta})"
            ChangeDirection.DECREASED ->
                "تناقص العداد من ${outcome.previousCount} إلى ${outcome.currentCount} (${outcome.delta})"
            ChangeDirection.UNCHANGED ->
                "تم الفحص: العداد ثابت عند ${outcome.currentCount}"
            ChangeDirection.ERROR ->
                outcome.errorMessage ?: "تعذر قراءة العداد من الصفحة"
        }
        _messages.tryEmit(msg)
    }

    fun onLivePageReading(totalCount: Int, rawText: String, source: String) {
        viewModelScope.launch {
            repository.recordLivePageReading(totalCount, rawText, source)
        }
    }

    fun onCustomElementPicked(cssSelector: String, elementText: String) {
        viewModelScope.launch {
            val parsed = CounterTextParser.parseTotalCount(
                rawText = elementText,
                allowStandaloneInteger = true,
            )
            if (parsed != null) {
                repository.updateCustomCssSelector(cssSelector)
                repository.recordLivePageReading(
                    totalCount = parsed,
                    rawText = elementText,
                    source = "CUSTOM_SELECTOR",
                )
                _messages.tryEmit("تم قفل العداد يدوياً ($parsed) من النص: \"$elementText\"")
            } else {
                _messages.tryEmit("العنصر المختار لا يحتوي على رقم واضح للعداد: \"$elementText\"")
            }
        }
    }

    fun resetToAutoDetection() {
        viewModelScope.launch {
            repository.updateCustomCssSelector("")
            _messages.tryEmit("تمت العودة إلى الاكتشاف التلقائي للعداد أسفل الأرقام")
        }
    }

    fun updateIntervalSeconds(seconds: Int) {
        viewModelScope.launch {
            repository.updateIntervalSeconds(seconds)
            _messages.tryEmit("تم ضبط الفحص كل ${formatIntervalArabic(seconds)}")
        }
    }

    fun updateTargetUrl(url: String) {
        viewModelScope.launch {
            val trimmed = url.trim()
            if (!trimmed.startsWith("https://")) {
                _messages.tryEmit("يجب أن يبدأ الرابط بـ https://")
                return@launch
            }
            repository.updateTargetUrl(trimmed)
            _messages.tryEmit("تم حفظ رابط المتابعة")
        }
    }

    fun restoreDefaultUrl() {
        viewModelScope.launch {
            repository.updateTargetUrl(MonitorTarget.DEFAULT_URL)
            _messages.tryEmit("تمت استعادة رابط فودافون RED الأصلي")
        }
    }

    fun setNotifyOnIncrease(enabled: Boolean) {
        viewModelScope.launch { repository.setNotifyOnIncrease(enabled) }
    }

    fun setNotifyOnDecrease(enabled: Boolean) {
        viewModelScope.launch { repository.setNotifyOnDecrease(enabled) }
    }

    fun setSoundEnabled(enabled: Boolean) {
        viewModelScope.launch { repository.setSoundEnabled(enabled) }
    }

    fun setVibrationEnabled(enabled: Boolean) {
        viewModelScope.launch { repository.setVibrationEnabled(enabled) }
    }

    fun triggerTestAlert() {
        viewModelScope.launch {
            repository.triggerTestIncreaseAlert()
            _messages.tryEmit("تم إرسال إشعار تجريبي للزيادة الفورية")
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            repository.clearHistory()
            _messages.tryEmit("تم مسح سجل التغيرات")
        }
    }

    fun formatIntervalArabic(seconds: Int): String = when {
        seconds < 60 -> "$seconds ثانية"
        seconds == 60 -> "دقيقة واحدة"
        seconds % 60 == 0 -> "${seconds / 60} دقائق"
        else -> "$seconds ثانية"
    }
}
