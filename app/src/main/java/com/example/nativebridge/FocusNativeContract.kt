package com.example.nativebridge

import com.example.data.model.AppCategory
import kotlinx.coroutines.flow.StateFlow

enum class PermissionType(val title: String) {
    USAGE_STATS("Usage Access"),
    ACCESSIBILITY_SERVICE("App Blocker Accessibility Service"),
    NOTIFICATIONS("Focus Timer Notifications")
}

enum class NativeIntegrationState(val label: String) {
    PERMISSIONS_REQUIRED("Permissions Required — Blocking Inactive"),
    PARTIAL_READY("Partial Setup — Grant Missing Permissions"),
    READY_TO_ENFORCE("Native Shield Armed & Ready"),
    ACTIVE_ENFORCING("Actively Enforcing Focus Shield")
}

enum class EnforcementSource {
    NONE,
    MANUAL_SESSION,
    SCHEDULED_WINDOW
}

enum class SessionEndReason {
    USER_STOPPED,
    TIMER_COMPLETED,
    FLEXIBLE_EXIT
}

data class NativePermissionStatus(
    val usageStatsGranted: Boolean,
    val accessibilityServiceEnabled: Boolean,
    val notificationsGranted: Boolean,
    val sdkInt: Int
) {
    val allCorePermissionsGranted: Boolean
        get() = usageStatsGranted && accessibilityServiceEnabled

    val integrationState: NativeIntegrationState
        get() = when {
            accessibilityServiceEnabled && usageStatsGranted -> NativeIntegrationState.READY_TO_ENFORCE
            accessibilityServiceEnabled || usageStatsGranted -> NativeIntegrationState.PARTIAL_READY
            else -> NativeIntegrationState.PERMISSIONS_REQUIRED
        }
}

data class InstalledAppInfo(
    val packageName: String,
    val appName: String,
    val category: AppCategory
)

data class AppDailyUsage(
    val packageName: String,
    val appName: String,
    val category: AppCategory,
    val foregroundTimeMs: Long
)

sealed interface UsageStatsResult {
    data object PermissionMissing : UsageStatsResult
    data class Available(
        val apps: List<AppDailyUsage>,
        val totalForegroundMs: Long,
        val capturedAtEpochMs: Long
    ) : UsageStatsResult
    data class Error(val message: String) : UsageStatsResult
}

data class MonitoringStatus(
    val integrationState: NativeIntegrationState,
    val permissionStatus: NativePermissionStatus,
    val activeSessionId: String?,
    val activeLabel: String?,
    val activeSource: EnforcementSource,
    val strictMode: Boolean,
    val sessionEndsAtEpochMs: Long,
    val lastDetectedPackage: String?,
    val lastEvaluatedEpochMs: Long,
    val blockedAttemptCount: Int,
    val activeScheduleTitle: String?,
    val diagnosticNote: String
)

sealed interface NativeSessionResult {
    data class Started(
        val enforcingOnDevice: Boolean,
        val warningMessage: String?
    ) : NativeSessionResult
    data object Ended : NativeSessionResult
    data class Rejected(val reason: String) : NativeSessionResult
}

/**
 * Typed contract for the Native Android Integration Layer.
 *
 * UI and ViewModels interact exclusively with this typed bridge for:
 * 1. Checking genuine Android OS permission readiness (never simulated).
 * 2. Enumerating installed launchable apps via PackageManager (<queries>).
 * 3. Querying real daily screen time via UsageStatsManager.
 * 4. Starting/ending deterministic local enforcement sessions & foreground service.
 * 5. Observing real-time monitoring & intervention telemetry.
 */
interface FocusNativeBridge {
    fun getPermissionStatus(): NativePermissionStatus
    fun refreshStatus()
    fun getInstalledApps(): List<InstalledAppInfo>
    fun getDailyUsageStats(): UsageStatsResult
    fun startFocusSession(
        sessionId: String,
        label: String,
        durationMinutes: Int,
        strictMode: Boolean,
        blockedPackages: Set<String>
    ): NativeSessionResult
    fun endFocusSession(reason: SessionEndReason): NativeSessionResult
    fun observeMonitoringStatus(): StateFlow<MonitoringStatus>
    fun openPermissionSettings(type: PermissionType): Result<Unit>
}
