package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.model.FocusPreferencesEntity
import com.example.nativebridge.MonitoringStatus
import com.example.nativebridge.PermissionType
import com.example.ui.viewmodel.RuleSelfTestResult

@Composable
fun SettingsAndIntegrationScreen(
    userEmail: String?,
    monitoringStatus: MonitoringStatus,
    preferences: FocusPreferencesEntity,
    selfTestResults: List<RuleSelfTestResult>,
    onRefreshStatus: () -> Unit,
    onOpenPermissionSettings: (PermissionType) -> Unit,
    onRunSelfTest: () -> Unit,
    onSavePreferences: (
        defaultDurationMinutes: Int,
        defaultStrictMode: Boolean,
        cooldownSeconds: Int,
        dailyScreenGoalMinutes: Int,
        shieldMessage: String,
        voiceBriefingEnabled: Boolean
    ) -> Unit,
    onSignOut: () -> Unit
) {
    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { onRefreshStatus() }
    )

    var defaultDuration by remember(preferences.defaultDurationMinutes) {
        mutableIntStateOf(preferences.defaultDurationMinutes)
    }
    var defaultStrict by remember(preferences.defaultStrictMode) {
        mutableStateOf(preferences.defaultStrictMode)
    }
    var cooldownSeconds by remember(preferences.cooldownSeconds) {
        mutableIntStateOf(preferences.cooldownSeconds)
    }
    var dailyGoalMinutes by remember(preferences.dailyScreenGoalMinutes) {
        mutableIntStateOf(preferences.dailyScreenGoalMinutes)
    }
    var shieldMessage by remember(preferences.shieldMessage) {
        mutableStateOf(preferences.shieldMessage)
    }
    var voiceEnabled by remember(preferences.voiceBriefingEnabled) {
        mutableStateOf(preferences.voiceBriefingEnabled)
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Native Setup & Settings", style = MaterialTheme.typography.headlineMedium)
                        Text(
                            text = "Honest OS permission status & deterministic rule diagnostics",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onRefreshStatus) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh status")
                    }
                }
            }

            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("Android Enforcement Permissions", style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = "Android requires explicit user consent in System Settings before any app can inspect foreground usage or intercept blocked apps.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        PermissionRow(
                            title = "1. App Blocker Accessibility Service",
                            description = "Detects foreground app transitions (TYPE_WINDOW_STATE_CHANGED) locally to launch the Focuss shield. Does not read screen text.",
                            granted = monitoringStatus.permissionStatus.accessibilityServiceEnabled,
                            instructions = "Settings → Accessibility → Downloaded apps → Focuss App Blocker → Turn On",
                            onAction = { onOpenPermissionSettings(PermissionType.ACCESSIBILITY_SERVICE) },
                            testTag = "setup_accessibility_button"
                        )

                        PermissionRow(
                            title = "2. Usage Access (UsageStatsManager)",
                            description = "Provides genuine daily app usage durations and category breakdown statistics.",
                            granted = monitoringStatus.permissionStatus.usageStatsGranted,
                            instructions = "Settings → Apps → Special app access → Usage access → Focuss → Allow",
                            onAction = { onOpenPermissionSettings(PermissionType.USAGE_STATS) },
                            testTag = "setup_usage_access_button"
                        )

                        PermissionRow(
                            title = "3. Focus Timer Notifications",
                            description = "Keeps the active focus countdown visible while FocusMonitorService runs.",
                            granted = monitoringStatus.permissionStatus.notificationsGranted,
                            instructions = "Required on Android 13+ for foreground timer indicator",
                            onAction = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    onOpenPermissionSettings(PermissionType.NOTIFICATIONS)
                                }
                            },
                            testTag = "setup_notifications_button"
                        )
                    }
                }
            }

            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.BugReport, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("Monitoring Diagnostics & Rule Self-Test", style = MaterialTheme.typography.titleMedium)
                        }
                        Text(
                            text = "State: ${monitoringStatus.integrationState.label}\n" +
                                "Source: ${monitoringStatus.activeSource.name}\n" +
                                "Last detected package: ${monitoringStatus.lastDetectedPackage ?: "None yet"}\n" +
                                "Intercepted attempts (session): ${monitoringStatus.blockedAttemptCount}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedButton(
                            onClick = onRunSelfTest,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("run_rule_self_test_button")
                        ) {
                            Text("Run Deterministic Rule Engine Tests")
                        }
                        selfTestResults.forEach { result ->
                            Surface(
                                color = if (result.passed) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                                } else {
                                    MaterialTheme.colorScheme.errorContainer
                                },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(
                                        text = "${if (result.passed) "PASS" else "FAIL"} • ${result.testName}",
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                    Text(
                                        text = result.detail,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Settings, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("Focus Preferences", style = MaterialTheme.typography.titleLarge)
                        }

                        Text("Default Duration: $defaultDuration min", style = MaterialTheme.typography.bodyMedium)
                        Slider(
                            value = defaultDuration.toFloat(),
                            onValueChange = { defaultDuration = it.toInt() },
                            valueRange = 5f..120f
                        )

                        Text("Strict Exit Cooldown: ${cooldownSeconds}s", style = MaterialTheme.typography.bodyMedium)
                        Slider(
                            value = cooldownSeconds.toFloat(),
                            onValueChange = { cooldownSeconds = it.toInt() },
                            valueRange = 5f..60f
                        )

                        Text("Daily Screen Time Goal: ${dailyGoalMinutes} min", style = MaterialTheme.typography.bodyMedium)
                        Slider(
                            value = dailyGoalMinutes.toFloat(),
                            onValueChange = { dailyGoalMinutes = it.toInt() },
                            valueRange = 30f..360f
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Default to Strict Mode", style = MaterialTheme.typography.bodyMedium)
                            Switch(checked = defaultStrict, onCheckedChange = { defaultStrict = it })
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Enable Voice Briefing Shortcuts", style = MaterialTheme.typography.bodyMedium)
                            Switch(checked = voiceEnabled, onCheckedChange = { voiceEnabled = it })
                        }

                        OutlinedTextField(
                            value = shieldMessage,
                            onValueChange = { shieldMessage = it.take(200) },
                            label = { Text("Shield Intervention Message") },
                            modifier = Modifier.fillMaxWidth()
                        )

                        Button(
                            onClick = {
                                onSavePreferences(
                                    defaultDuration,
                                    defaultStrict,
                                    cooldownSeconds,
                                    dailyGoalMinutes,
                                    shieldMessage,
                                    voiceEnabled
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("save_preferences_button")
                        ) {
                            Text("Save Preferences")
                        }
                    }
                }
            }

            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("Native Architecture Documentation", style = MaterialTheme.typography.titleMedium)
                        }
                        Text(
                            text = "• Typed Native Layer: FocusNativeBridge defines getPermissionStatus(), getInstalledApps(), getDailyUsageStats(), startFocusSession(), endFocusSession(), and observeMonitoringStatus().\n" +
                                "• Local Deterministic Blocking: FocusAccessibilityService evaluates FocusRuleEvaluator against LocalEnforcementStore in <1ms with zero network or Gemini calls.\n" +
                                "• Play Policy Alignment: Uses <queries> MAIN/LAUNCHER instead of QUERY_ALL_PACKAGES, zero broad storage permissions, and transparent user consent.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Signed In", style = MaterialTheme.typography.labelSmall)
                            Text(userEmail ?: "Google Account", style = MaterialTheme.typography.bodyMedium)
                        }
                        OutlinedButton(
                            onClick = onSignOut,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier.testTag("sign_out_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.size(6.dp))
                            Text("Sign Out")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionRow(
    title: String,
    description: String,
    granted: Boolean,
    instructions: String,
    onAction: () -> Unit,
    testTag: String
) {
    Surface(
        color = if (granted) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        },
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Icon(
                    imageVector = if (granted) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
                    contentDescription = if (granted) "Granted" else "Not granted",
                    tint = if (granted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                )
            }
            Text(description, style = MaterialTheme.typography.bodySmall)
            Text(
                text = if (granted) "Status: Granted and active" else "Setup: $instructions",
                style = MaterialTheme.typography.labelSmall,
                color = if (granted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(
                onClick = onAction,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(testTag)
            ) {
                Text(if (granted) "Review in Android Settings" else "Open Permission Settings")
            }
        }
    }
}
