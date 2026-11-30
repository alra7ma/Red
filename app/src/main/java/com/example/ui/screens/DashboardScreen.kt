package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.ChangeDirection
import com.example.ui.MonitorUiState
import com.example.ui.components.SnapshotRowCard
import com.example.ui.components.TelemetrySparklineCard
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.VodafoneCrimson
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DashboardScreen(
    state: MonitorUiState,
    hasNotificationPermission: Boolean,
    onRequestNotificationPermission: () -> Unit,
    onStartMonitoring: () -> Unit,
    onStopMonitoring: () -> Unit,
    onCheckNow: () -> Unit,
    onOpenLivePickerTab: () -> Unit,
    onOpenHistoryTab: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val prefs = state.prefs
    val runtime = state.runtime
    val isActive = runtime.isServiceRunning || prefs.isMonitoringEnabled

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(isActive, runtime.nextCheckTimestampMs) {
        while (isActive) {
            nowMs = System.currentTimeMillis()
            delay(1000L)
        }
    }

    val remainingSeconds = runtime.nextCheckTimestampMs?.let {
        ((it - nowMs) / 1000L).coerceAtLeast(0L)
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (!hasNotificationPermission) {
            item {
                NotificationPermissionBanner(onRequestPermission = onRequestNotificationPermission)
            }
        }

        item {
            HeroCounterCard(
                totalCount = prefs.lastKnownCount,
                lastDelta = prefs.lastDelta,
                lastDirection = prefs.lastDirection,
                rawText = prefs.lastRawText,
                extractionSource = prefs.lastExtractionSource,
                customSelectorActive = prefs.customCssSelector.isNotBlank(),
                lastError = prefs.lastErrorMessage,
                isMonitoringActive = isActive,
                isCheckingNow = runtime.isCheckingNow,
                remainingSeconds = remainingSeconds,
                onStartMonitoring = onStartMonitoring,
                onStopMonitoring = onStopMonitoring,
                onCheckNow = onCheckNow,
                onOpenLivePickerTab = onOpenLivePickerTab,
                onOpenBrowser = {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(prefs.targetUrl))
                    context.startActivity(intent)
                },
            )
        }

        item {
            TelemetryStatsGrid(
                totalChecks = prefs.totalChecksCount,
                increasesCount = prefs.increaseAlertsCount,
                decreasesCount = prefs.decreaseEventsCount,
                lastCheckMs = prefs.lastCheckTimestampMs,
                minCount = prefs.minObservedCount,
                maxCount = prefs.maxObservedCount,
            )
        }

        item {
            TelemetrySparklineCard(points = state.chartPoints)
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.recent_changes_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                if (state.history.isNotEmpty()) {
                    TextButton(
                        onClick = onOpenHistoryTab,
                        modifier = Modifier.testTag("view_all_history_button"),
                    ) {
                        Text(text = stringResource(R.string.view_all_history))
                    }
                }
            }
        }

        if (state.history.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                    ),
                    border = BorderStroke(
                        1.dp,
                        MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                    ),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = stringResource(R.string.empty_history_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.empty_history_tip),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            items(state.history.take(3), key = { it.id }) { snapshot ->
                SnapshotRowCard(snapshot = snapshot)
            }
        }
    }
}

@Composable
private fun NotificationPermissionBanner(onRequestPermission: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.NotificationsActive,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(28.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.perm_notif_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Text(
                    text = stringResource(R.string.perm_notif_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                )
            }
            Button(
                onClick = onRequestPermission,
                modifier = Modifier.testTag("grant_notifications_button"),
            ) {
                Text(text = stringResource(R.string.perm_notif_action))
            }
        }
    }
}

@Composable
private fun HeroCounterCard(
    totalCount: Int?,
    lastDelta: Int,
    lastDirection: ChangeDirection,
    rawText: String,
    extractionSource: String,
    customSelectorActive: Boolean,
    lastError: String?,
    isMonitoringActive: Boolean,
    isCheckingNow: Boolean,
    remainingSeconds: Long?,
    onStartMonitoring: () -> Unit,
    onStopMonitoring: () -> Unit,
    onCheckNow: () -> Unit,
    onOpenLivePickerTab: () -> Unit,
    onOpenBrowser: () -> Unit,
) {
    val pulseTransition = rememberInfiniteTransition(label = "radarPulse")
    val pulseScale by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.45f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100),
            repeatMode = RepeatMode.Restart,
        ),
        label = "pulseScale",
    )
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.7f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100),
            repeatMode = RepeatMode.Restart,
        ),
        label = "pulseAlpha",
    )

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = ObsidianBg),
        border = BorderStroke(
            width = 1.dp,
            color = if (isMonitoringActive) VodafoneCrimson.copy(alpha = 0.6f)
            else Color.White.copy(alpha = 0.12f),
        ),
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Image(
                painter = painterResource(id = R.drawable.img_telemetry_wave),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .matchParentSize()
                    .alpha(0.32f),
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xCC101116),
                                Color(0xEB101116),
                            )
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = CircleShape,
                        color = if (isMonitoringActive) SignalEmerald.copy(alpha = 0.16f)
                        else Color.White.copy(alpha = 0.10f),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (isMonitoringActive) {
                                    Box(
                                        modifier = Modifier
                                            .size(12.dp)
                                            .scale(pulseScale)
                                            .clip(CircleShape)
                                            .background(SignalEmerald.copy(alpha = pulseAlpha)),
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (isMonitoringActive) SignalEmerald else Color.Gray
                                        ),
                                )
                            }
                            Text(
                                text = when {
                                    isCheckingNow -> stringResource(R.string.status_scanning_now)
                                    isMonitoringActive -> stringResource(R.string.status_monitoring_active)
                                    else -> stringResource(R.string.status_monitoring_idle)
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White,
                            )
                        }
                    }

                    if (isMonitoringActive && remainingSeconds != null && !isCheckingNow) {
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = Color.White.copy(alpha = 0.08f),
                        ) {
                            Text(
                                text = "التحديث خلال ${remainingSeconds}ث",
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFD0D5E0),
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                Text(
                    text = stringResource(R.string.total_numbers_label),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFFB8BECC),
                )

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    AnimatedContent(
                        targetState = totalCount?.toString() ?: stringResource(R.string.no_reading_yet),
                        label = "counterNumber",
                    ) { valueStr ->
                        Text(
                            text = valueStr,
                            style = MaterialTheme.typography.displayLarge,
                            color = Color.White,
                            modifier = Modifier.testTag("hero_total_count"),
                        )
                    }

                    if (lastDelta != 0 && totalCount != null) {
                        val isUp = lastDelta > 0
                        val badgeColor = if (isUp) SignalEmerald else SignalAmber
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = badgeColor.copy(alpha = 0.20f),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = if (isUp) Icons.AutoMirrored.Filled.TrendingUp
                                    else Icons.AutoMirrored.Filled.TrendingDown,
                                    contentDescription = null,
                                    tint = badgeColor,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = if (isUp) "+$lastDelta" else "$lastDelta",
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontFamily = JetBrainsMonoFamily,
                                        fontWeight = FontWeight.Bold,
                                    ),
                                    color = badgeColor,
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                if (rawText.isNotBlank()) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = Color.White.copy(alpha = 0.08f),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = "${stringResource(R.string.raw_counter_prefix)} \"$rawText\"",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFE3E7F0),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val modeLabel = if (customSelectorActive || extractionSource == "CUSTOM_SELECTOR") {
                                "المصدر: عنصر محدد يدوياً أسفل الأرقام"
                            } else {
                                "المصدر: قراءة تلقائية من العداد أسفل الأرقام"
                            }
                            Text(
                                text = modeLabel,
                                style = MaterialTheme.typography.labelMedium,
                                color = Color(0xFF9EA5B5),
                            )
                        }
                    }
                } else {
                    Text(
                        text = stringResource(R.string.no_reading_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFF9EA5B5),
                    )
                }

                if (!lastError.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = Color(0x33FF5252),
                    ) {
                        Text(
                            text = lastError,
                            modifier = Modifier.padding(10.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color(0xFFFFB4AB),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                // Primary start/stop monitoring button
                Button(
                    onClick = if (isMonitoringActive) onStopMonitoring else onStartMonitoring,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("toggle_monitoring_button"),
                    shape = MaterialTheme.shapes.medium,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isMonitoringActive) Color(0xFF2D313D) else VodafoneCrimson,
                        contentColor = Color.White,
                    ),
                ) {
                    Icon(
                        imageVector = if (isMonitoringActive) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                        contentDescription = null,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isMonitoringActive) {
                            stringResource(R.string.btn_stop_monitoring)
                        } else {
                            stringResource(R.string.btn_start_monitoring)
                        },
                        style = MaterialTheme.typography.labelLarge,
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    FilledTonalButton(
                        onClick = onCheckNow,
                        enabled = !isCheckingNow,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("check_now_button"),
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        if (isCheckingNow) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.btn_check_now),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    OutlinedButton(
                        onClick = onOpenLivePickerTab,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("open_picker_button"),
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = Color.White,
                        ),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.TouchApp,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "معاينة وتحديد",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                TextButton(
                    onClick = onOpenBrowser,
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .testTag("open_external_browser_button"),
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = Color(0xFFD0D5E0),
                    ),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = stringResource(R.string.btn_open_browser))
                }
            }
        }
    }
}

@Composable
private fun TelemetryStatsGrid(
    totalChecks: Int,
    increasesCount: Int,
    decreasesCount: Int,
    lastCheckMs: Long?,
    minCount: Int?,
    maxCount: Int?,
) {
    val lastTimeLabel = lastCheckMs?.let {
        SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(it))
    } ?: "—"

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            StatTile(
                title = stringResource(R.string.stat_increases),
                value = increasesCount.toString(),
                accent = SignalEmerald,
                modifier = Modifier.weight(1f),
            )
            StatTile(
                title = stringResource(R.string.stat_decreases),
                value = decreasesCount.toString(),
                accent = SignalAmber,
                modifier = Modifier.weight(1f),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            StatTile(
                title = stringResource(R.string.stat_checks),
                value = totalChecks.toString(),
                accent = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f),
            )
            StatTile(
                title = stringResource(R.string.stat_last_check),
                value = if (minCount != null && maxCount != null) "$lastTimeLabel ($minCount–$maxCount)"
                else lastTimeLabel,
                accent = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun StatTile(
    title: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
        ),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.Bold,
                ),
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
