package com.example.ui.screens

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.model.AppCategory
import com.example.data.model.FocusPreferencesEntity
import com.example.data.model.FocusSessionRecord
import com.example.data.model.SessionStatus
import com.example.nativebridge.AppDailyUsage
import com.example.nativebridge.FocusRuleEvaluator
import com.example.nativebridge.PermissionType
import com.example.nativebridge.UsageStatsResult
import com.example.ui.viewmodel.UiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun StatsAndHistoryScreen(
    usageStatsState: UsageStatsResult,
    sessionsState: UiState<List<FocusSessionRecord>>,
    preferences: FocusPreferencesEntity,
    onRefreshUsage: () -> Unit,
    onOpenPermissionSettings: (PermissionType) -> Unit,
    onDeleteSession: (String) -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxSize()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Usage & Focus History", style = MaterialTheme.typography.headlineMedium)
                IconButton(onClick = onRefreshUsage) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh statistics")
                }
            }

            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            ) {
                SegmentedButton(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    modifier = Modifier.testTag("tab_daily_usage")
                ) {
                    Text("Daily Usage")
                }
                SegmentedButton(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    modifier = Modifier.testTag("tab_focus_history")
                ) {
                    Text("Focus History")
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            if (selectedTab == 0) {
                DailyUsageTab(
                    usageStatsState = usageStatsState,
                    dailyGoalMinutes = preferences.dailyScreenGoalMinutes,
                    onOpenUsageSettings = { onOpenPermissionSettings(PermissionType.USAGE_STATS) }
                )
            } else {
                FocusHistoryTab(
                    sessionsState = sessionsState,
                    onDeleteSession = onDeleteSession
                )
            }
        }
    }
}

@Composable
private fun DailyUsageTab(
    usageStatsState: UsageStatsResult,
    dailyGoalMinutes: Int,
    onOpenUsageSettings: () -> Unit
) {
    when (usageStatsState) {
        UsageStatsResult.PermissionMissing -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.LockOpen,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(44.dp)
                        )
                        Text(
                            text = "Usage Access Permission Needed",
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            text = "Focuss reads genuine daily app screen time directly from Android's UsageStatsManager. No synthetic or mock statistics are generated when permission is missing.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = onOpenUsageSettings,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("grant_usage_access_stats_button")
                        ) {
                            Text("Grant Usage Access in Android Settings")
                        }
                    }
                }
            }
        }
        is UsageStatsResult.Error -> {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                modifier = Modifier.padding(16.dp)
            ) {
                Text(
                    text = usageStatsState.message,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(16.dp)
                )
            }
        }
        is UsageStatsResult.Available -> {
            val categoryTotals = remember(usageStatsState) {
                AppCategory.entries.map { cat ->
                    cat to usageStatsState.apps.filter { it.category == cat }.sumOf { it.foregroundTimeMs }
                }.filter { it.second > 0L }.sortedByDescending { it.second }
            }

            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    val totalMin = (usageStatsState.totalForegroundMs / 60_000L).toInt()
                    val overGoal = totalMin > dailyGoalMinutes
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Today's Device Screen Time", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = FocusRuleEvaluator.formatDurationMs(usageStatsState.totalForegroundMs),
                                style = MaterialTheme.typography.displayLarge,
                                color = if (overGoal) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "Daily goal: ${dailyGoalMinutes}m • Measured via UsageStatsManager",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                if (categoryTotals.isNotEmpty()) {
                    item {
                        CategoryUsageChartCard(categoryTotals = categoryTotals)
                    }
                }

                if (usageStatsState.apps.isEmpty()) {
                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            Row(
                                modifier = Modifier.padding(20.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.BarChart, contentDescription = null)
                                Text(
                                    text = "No foreground app usage recorded yet today.",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                    }
                } else {
                    items(usageStatsState.apps.take(25), key = { it.packageName }) { item ->
                        UsageAppRow(item = item, totalMs = usageStatsState.totalForegroundMs)
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryUsageChartCard(categoryTotals: List<Pair<AppCategory, Long>>) {
    val maxMs = categoryTotals.maxOfOrNull { it.second }?.coerceAtLeast(1L) ?: 1L
    val barColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.surfaceVariant

    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Category Breakdown", style = MaterialTheme.typography.titleMedium)
            categoryTotals.forEach { (category, durationMs) ->
                val fraction = (durationMs.toFloat() / maxMs.toFloat()).coerceIn(0.04f, 1f)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(category.displayName, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            FocusRuleEvaluator.formatDurationMs(durationMs),
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                    ) {
                        drawRoundRect(
                            color = trackColor,
                            size = size,
                            cornerRadius = CornerRadius(8f, 8f)
                        )
                        drawRoundRect(
                            color = barColor,
                            size = Size(width = size.width * fraction, height = size.height),
                            cornerRadius = CornerRadius(8f, 8f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UsageAppRow(item: AppDailyUsage, totalMs: Long) {
    val pct = if (totalMs > 0L) ((item.foregroundTimeMs * 100) / totalMs).toInt() else 0
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(item.appName, style = MaterialTheme.typography.titleMedium)
                Text(
                    "${item.category.displayName} • $pct% of today",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = FocusRuleEvaluator.formatDurationMs(item.foregroundTimeMs),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun FocusHistoryTab(
    sessionsState: UiState<List<FocusSessionRecord>>,
    onDeleteSession: (String) -> Unit
) {
    when (sessionsState) {
        UiState.Loading -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        is UiState.Error -> {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                modifier = Modifier.padding(16.dp)
            ) {
                Text(
                    text = sessionsState.message,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(16.dp)
                )
            }
        }
        is UiState.Success -> {
            val sessions = sessionsState.data
            val totalMinutes = sessions.sumOf { it.actualMinutes }
            val completedCount = sessions.count { it.statusEnum == SessionStatus.COMPLETED }
            val totalInterventions = sessions.sumOf { it.interventionsCount }

            val dateFormatter = remember { SimpleDateFormat("MMM d • HH:mm", Locale.getDefault()) }

            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        SummaryMetricCard("Focused", "${totalMinutes}m", Modifier.weight(1f))
                        SummaryMetricCard("Completed", "$completedCount", Modifier.weight(1f))
                        SummaryMetricCard("Shielded", "$totalInterventions", Modifier.weight(1f))
                    }
                }

                if (sessions.isEmpty()) {
                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.History,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(36.dp)
                                )
                                Text("No Focus Sessions Yet", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Start your first focus timer on the Focus tab to track completed minutes and blocked distractions.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    items(sessions, key = { it.id }) { session ->
                        val statusColor = when (session.statusEnum) {
                            SessionStatus.COMPLETED -> MaterialTheme.colorScheme.primaryContainer
                            SessionStatus.ACTIVE -> MaterialTheme.colorScheme.tertiaryContainer
                            SessionStatus.CANCELLED -> MaterialTheme.colorScheme.surfaceVariant
                        }
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(session.label, style = MaterialTheme.typography.titleMedium)
                                        Surface(color = statusColor, shape = RoundedCornerShape(6.dp)) {
                                            Text(
                                                text = session.status,
                                                style = MaterialTheme.typography.labelSmall,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = "${dateFormatter.format(Date(session.startedAtMs))} • ${session.actualMinutes}/${session.plannedMinutes} min • ${if (session.strictMode) "Strict" else "Flexible"}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = "${session.blockedAppsCount} apps targeted • ${session.interventionsCount} distractions intercepted",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                if (session.statusEnum != SessionStatus.ACTIVE) {
                                    IconButton(onClick = { onDeleteSession(session.id) }) {
                                        Icon(
                                            imageVector = Icons.Default.DeleteOutline,
                                            contentDescription = "Delete history entry"
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryMetricCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(value, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
