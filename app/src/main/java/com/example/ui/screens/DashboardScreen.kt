package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.BlockedAppEntity
import com.example.data.model.FocusPreferencesEntity
import com.example.nativebridge.MonitoringStatus
import com.example.nativebridge.NativeIntegrationState
import com.example.ui.viewmodel.UiState
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DashboardScreen(
    monitoringStatus: MonitoringStatus,
    remainingSeconds: Long,
    blockedAppsState: UiState<List<BlockedAppEntity>>,
    preferences: FocusPreferencesEntity,
    actionMessage: String?,
    onStartSession: (label: String, durationMinutes: Int, strictMode: Boolean) -> Unit,
    onStopSession: () -> Unit,
    onRefreshPermissions: () -> Unit,
    onNavigateToApps: () -> Unit,
    onNavigateToSetup: () -> Unit,
    onDismissMessage: () -> Unit
) {
    val blockedApps = (blockedAppsState as? UiState.Success)?.data?.filter { it.blocked }.orEmpty()
    val isSessionActive = monitoringStatus.activeSessionId != null && remainingSeconds > 0L

    var selectedMinutes by remember(preferences.defaultDurationMinutes) {
        mutableIntStateOf(preferences.defaultDurationMinutes.coerceIn(5, 180))
    }
    var strictMode by remember(preferences.defaultStrictMode) {
        mutableStateOf(preferences.defaultStrictMode)
    }
    var sessionLabel by remember { mutableStateOf("Deep Work Sprint") }
    var showStrictExitDialog by remember { mutableStateOf(false) }

    val presets = listOf(15, 25, 45, 60, 90)

    if (showStrictExitDialog) {
        StrictExitConfirmationDialog(
            cooldownSeconds = preferences.cooldownSeconds.coerceIn(5, 60),
            onConfirmStop = {
                showStrictExitDialog = false
                onStopSession()
            },
            onDismiss = { showStrictExitDialog = false }
        )
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                AnimatedVisibility(visible = actionMessage != null) {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = actionMessage.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = onDismissMessage) {
                                Text("Dismiss")
                            }
                        }
                    }
                }
            }

            item {
                NativeIntegrationStatusCard(
                    status = monitoringStatus,
                    onRefresh = onRefreshPermissions,
                    onOpenSetup = onNavigateToSetup
                )
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isSessionActive) "Active Focus Session" else "Focus Timer",
                                style = MaterialTheme.typography.titleLarge
                            )
                            Surface(
                                color = if (isSessionActive && monitoringStatus.strictMode || !isSessionActive && strictMode) {
                                    MaterialTheme.colorScheme.tertiaryContainer
                                } else {
                                    MaterialTheme.colorScheme.primaryContainer
                                },
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = if (isSessionActive) {
                                        if (monitoringStatus.strictMode) "STRICT" else "FLEXIBLE"
                                    } else {
                                        if (strictMode) "STRICT" else "FLEXIBLE"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isSessionActive && monitoringStatus.strictMode || !isSessionActive && strictMode) {
                                        MaterialTheme.colorScheme.onTertiaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    },
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }

                        val totalSeconds = (if (isSessionActive) selectedMinutes else selectedMinutes) * 60f
                        val displaySeconds = if (isSessionActive) remainingSeconds else selectedMinutes * 60L
                        val progress = if (isSessionActive && totalSeconds > 0f) {
                            (remainingSeconds.toFloat() / totalSeconds).coerceIn(0f, 1f)
                        } else {
                            1f
                        }

                        FocusTimerRing(
                            remainingSeconds = displaySeconds,
                            progress = progress,
                            isActive = isSessionActive,
                            subtitle = if (isSessionActive) {
                                monitoringStatus.activeLabel ?: "Focus Session"
                            } else {
                                "Ready • ${blockedApps.size} apps targeted"
                            }
                        )

                        if (!isSessionActive) {
                            OutlinedTextField(
                                value = sessionLabel,
                                onValueChange = { sessionLabel = it.take(80) },
                                label = { Text("Session Goal") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("session_label_input")
                            )

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                presets.forEach { mins ->
                                    FilterChip(
                                        selected = selectedMinutes == mins,
                                        onClick = { selectedMinutes = mins },
                                        label = { Text("${mins}m") },
                                        modifier = Modifier.testTag("duration_preset_$mins")
                                    )
                                }
                            }

                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Enforcement Mode",
                                    style = MaterialTheme.typography.labelLarge
                                )
                                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                    SegmentedButton(
                                        selected = strictMode,
                                        onClick = { strictMode = true },
                                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                                        modifier = Modifier.testTag("mode_strict_button")
                                    ) {
                                        Text("Strict")
                                    }
                                    SegmentedButton(
                                        selected = !strictMode,
                                        onClick = { strictMode = false },
                                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                                        modifier = Modifier.testTag("mode_flexible_button")
                                    ) {
                                        Text("Flexible")
                                    }
                                }
                                Text(
                                    text = if (strictMode) {
                                        "Strict requires a ${preferences.cooldownSeconds}s deliberate cooldown before cancelling early."
                                    } else {
                                        "Flexible lets you stop or adjust your session immediately if priorities shift."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            Button(
                                onClick = {
                                    onStartSession(
                                        sessionLabel.ifBlank { "Deep Focus" },
                                        selectedMinutes,
                                        strictMode
                                    )
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(54.dp)
                                    .testTag("start_focus_button")
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null)
                                Spacer(modifier = Modifier.size(8.dp))
                                Text("Start Focus Session ($selectedMinutes min)")
                            }
                        } else {
                            if (!monitoringStatus.permissionStatus.accessibilityServiceEnabled) {
                                Surface(
                                    color = MaterialTheme.colorScheme.errorContainer,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "Timer running without OS blocking: Accessibility Service is disabled. Enable it in Setup to intercept apps.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.padding(12.dp)
                                    )
                                }
                            }

                            OutlinedButton(
                                onClick = {
                                    if (monitoringStatus.strictMode) {
                                        showStrictExitDialog = true
                                    } else {
                                        onStopSession()
                                    }
                                },
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                                    .testTag("stop_focus_button")
                            ) {
                                Icon(
                                    imageVector = if (monitoringStatus.strictMode) Icons.Default.Lock else Icons.Default.Stop,
                                    contentDescription = null
                                )
                                Spacer(modifier = Modifier.size(8.dp))
                                Text(
                                    if (monitoringStatus.strictMode) "Request Strict Exit" else "End Focus Session"
                                )
                            }
                        }
                    }
                }
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Selected Blocked Apps (${blockedApps.size})",
                                style = MaterialTheme.typography.titleMedium
                            )
                            TextButton(
                                onClick = onNavigateToApps,
                                modifier = Modifier.testTag("manage_blocked_apps_button")
                            ) {
                                Text("Manage")
                            }
                        }

                        if (blockedApps.isEmpty()) {
                            Text(
                                text = "No distracting apps or games selected yet. Tap Manage to pick installed apps from your device.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                blockedApps.take(10).forEach { app ->
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Text(
                                            text = "${app.appName} • ${app.categoryEnum.displayName}",
                                            style = MaterialTheme.typography.bodySmall,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                        )
                                    }
                                }
                                if (blockedApps.size > 10) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Text(
                                            text = "+${blockedApps.size - 10} more",
                                            style = MaterialTheme.typography.labelSmall,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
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
private fun NativeIntegrationStatusCard(
    status: MonitoringStatus,
    onRefresh: () -> Unit,
    onOpenSetup: () -> Unit
) {
    val isReady = status.integrationState == NativeIntegrationState.READY_TO_ENFORCE ||
        status.integrationState == NativeIntegrationState.ACTIVE_ENFORCING
    val containerColor = when (status.integrationState) {
        NativeIntegrationState.ACTIVE_ENFORCING -> MaterialTheme.colorScheme.primaryContainer
        NativeIntegrationState.READY_TO_ENFORCE -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
        NativeIntegrationState.PARTIAL_READY -> MaterialTheme.colorScheme.tertiaryContainer
        NativeIntegrationState.PERMISSIONS_REQUIRED -> MaterialTheme.colorScheme.errorContainer
    }
    val contentColor = when (status.integrationState) {
        NativeIntegrationState.ACTIVE_ENFORCING,
        NativeIntegrationState.READY_TO_ENFORCE -> MaterialTheme.colorScheme.onPrimaryContainer
        NativeIntegrationState.PARTIAL_READY -> MaterialTheme.colorScheme.onTertiaryContainer
        NativeIntegrationState.PERMISSIONS_REQUIRED -> MaterialTheme.colorScheme.onErrorContainer
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = containerColor),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpenSetup() }
            .testTag("native_status_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (isReady) Icons.Default.CheckCircle else Icons.Default.Warning,
                        contentDescription = null,
                        tint = contentColor
                    )
                    Text(
                        text = status.integrationState.label,
                        style = MaterialTheme.typography.titleMedium,
                        color = contentColor
                    )
                }
                IconButton(onClick = onRefresh) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Refresh Android permission status",
                        tint = contentColor
                    )
                }
            }
            Text(
                text = status.diagnosticNote,
                style = MaterialTheme.typography.bodySmall,
                color = contentColor
            )
            if (!isReady) {
                OutlinedButton(
                    onClick = onOpenSetup,
                    modifier = Modifier.testTag("open_permission_setup_button")
                ) {
                    Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.size(6.dp))
                    Text("Configure Android Permissions")
                }
            }
        }
    }
}

@Composable
private fun FocusTimerRing(
    remainingSeconds: Long,
    progress: Float,
    isActive: Boolean,
    subtitle: String
) {
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val activeColor = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary
    val mins = remainingSeconds / 60L
    val secs = remainingSeconds % 60L

    Box(
        modifier = Modifier.size(210.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeWidth = 14.dp.toPx()
            drawArc(
                color = trackColor,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
            )
            drawArc(
                color = activeColor,
                startAngle = -90f,
                sweepAngle = 360f * progress,
                useCenter = false,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = Icons.Default.Shield,
                contentDescription = null,
                tint = activeColor,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = String.format("%02d:%02d", mins, secs),
                style = MaterialTheme.typography.displayLarge.copy(fontWeight = FontWeight.Bold)
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun StrictExitConfirmationDialog(
    cooldownSeconds: Int,
    onConfirmStop: () -> Unit,
    onDismiss: () -> Unit
) {
    var secondsLeft by remember { mutableIntStateOf(cooldownSeconds) }
    LaunchedEffect(cooldownSeconds) {
        while (secondsLeft > 0) {
            delay(1000L)
            secondsLeft -= 1
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Lock, contentDescription = null) },
        title = { Text("Strict Mode Active") },
        text = {
            Text(
                if (secondsLeft > 0) {
                    "You enabled Strict Shield for this session. Wait $secondsLeft seconds to confirm ending early, or stay focused."
                } else {
                    "Cooldown complete. Are you sure you want to end this strict focus session early?"
                }
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirmStop,
                enabled = secondsLeft <= 0,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
            ) {
                Text(if (secondsLeft > 0) "Wait (${secondsLeft}s)" else "End Session")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Keep Focusing")
            }
        }
    )
}
