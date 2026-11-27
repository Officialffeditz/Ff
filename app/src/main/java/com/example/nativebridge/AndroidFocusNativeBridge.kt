package com.example.nativebridge

import android.Manifest
import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.provider.Settings
import android.text.TextUtils
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.data.model.AppCategory
import kotlinx.coroutines.flow.StateFlow
import java.util.Calendar

class AndroidFocusNativeBridge(
    context: Context
) : FocusNativeBridge {

    private val appContext = context.applicationContext

    init {
        refreshStatus()
    }

    override fun getPermissionStatus(): NativePermissionStatus {
        val usageGranted = hasUsageStatsPermission()
        val accessibilityGranted = isAccessibilityServiceEnabled()
        val notificationsGranted = hasNotificationPermission()
        return NativePermissionStatus(
            usageStatsGranted = usageGranted,
            accessibilityServiceEnabled = accessibilityGranted,
            notificationsGranted = notificationsGranted,
            sdkInt = Build.VERSION.SDK_INT
        )
    }

    override fun refreshStatus() {
        LocalEnforcementStore.refreshTelemetry(appContext, getPermissionStatus())
    }

    override fun getInstalledApps(): List<InstalledAppInfo> {
        val pm = appContext.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(mainIntent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(mainIntent, 0)
        }

        val seenPackages = HashSet<String>()
        return resolveInfos.mapNotNull { info ->
            val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
            if (pkg == appContext.packageName || !seenPackages.add(pkg)) return@mapNotNull null
            val appInfo = info.activityInfo?.applicationInfo
            val label = info.loadLabel(pm)?.toString()?.trim().takeUnless { it.isNullOrBlank() } ?: pkg
            val category = classifyApp(pkg, appInfo)
            InstalledAppInfo(
                packageName = pkg,
                appName = label,
                category = category
            )
        }.sortedBy { it.appName.lowercase() }
    }

    override fun getDailyUsageStats(): UsageStatsResult {
        if (!hasUsageStatsPermission()) {
            return UsageStatsResult.PermissionMissing
        }
        return try {
            val usageStatsManager = appContext.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
                ?: return UsageStatsResult.Error("UsageStatsManager unavailable on this device.")

            val now = System.currentTimeMillis()
            val startOfDay = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis

            val stats = usageStatsManager.queryUsageStats(
                UsageStatsManager.INTERVAL_DAILY,
                startOfDay,
                now
            ).orEmpty()

            val pm = appContext.packageManager
            val aggregated = mutableMapOf<String, Long>()
            for (stat in stats) {
                val pkg = stat.packageName ?: continue
                if (pkg == appContext.packageName) continue
                val fgTime = stat.totalTimeInForeground
                if (fgTime > 0L) {
                    aggregated[pkg] = maxOf(aggregated[pkg] ?: 0L, fgTime)
                }
            }

            val items = aggregated.entries.mapNotNull { (pkg, fgTimeMs) ->
                val appInfo = try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0L))
                    } else {
                        @Suppress("DEPRECATION")
                        pm.getApplicationInfo(pkg, 0)
                    }
                } catch (_: PackageManager.NameNotFoundException) {
                    null
                }
                val appName = appInfo?.let { pm.getApplicationLabel(it).toString() } ?: pkg
                val category = classifyApp(pkg, appInfo)
                AppDailyUsage(
                    packageName = pkg,
                    appName = appName,
                    category = category,
                    foregroundTimeMs = fgTimeMs
                )
            }.sortedByDescending { it.foregroundTimeMs }

            UsageStatsResult.Available(
                apps = items,
                totalForegroundMs = items.sumOf { it.foregroundTimeMs },
                capturedAtEpochMs = now
            )
        } catch (e: SecurityException) {
            UsageStatsResult.PermissionMissing
        } catch (e: Exception) {
            UsageStatsResult.Error(e.localizedMessage ?: "Failed to query Android usage statistics.")
        }
    }

    override fun startFocusSession(
        sessionId: String,
        label: String,
        durationMinutes: Int,
        strictMode: Boolean,
        blockedPackages: Set<String>
    ): NativeSessionResult {
        if (durationMinutes !in 1..720) {
            return NativeSessionResult.Rejected("Focus duration must be between 1 and 720 minutes.")
        }
        val endsAt = System.currentTimeMillis() + durationMinutes * 60_000L
        LocalEnforcementStore.startManualSession(
            context = appContext,
            sessionId = sessionId,
            label = label,
            endsAtEpochMs = endsAt,
            strictMode = strictMode,
            blockedPackages = blockedPackages
        )

        val permStatus = getPermissionStatus()
        startForegroundMonitorService(label, endsAt, strictMode)
        LocalEnforcementStore.refreshTelemetry(appContext, permStatus)

        val warning = when {
            !permStatus.accessibilityServiceEnabled ->
                "Timer started, but native app blocking is NOT enforcing yet because Accessibility Service is disabled."
            blockedPackages.isEmpty() ->
                "Timer started with 0 blocked apps selected. Select distracting apps in the Blocklist tab."
            else -> null
        }

        return NativeSessionResult.Started(
            enforcingOnDevice = permStatus.accessibilityServiceEnabled && blockedPackages.isNotEmpty(),
            warningMessage = warning
        )
    }

    override fun endFocusSession(reason: SessionEndReason): NativeSessionResult {
        LocalEnforcementStore.endManualSession(appContext)
        stopForegroundMonitorService()
        refreshStatus()
        return NativeSessionResult.Ended
    }

    override fun observeMonitoringStatus(): StateFlow<MonitoringStatus> =
        LocalEnforcementStore.monitoringStatus

    override fun openPermissionSettings(type: PermissionType): Result<Unit> {
        return try {
            val intent = when (type) {
                PermissionType.USAGE_STATS -> Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
                PermissionType.ACCESSIBILITY_SERVICE -> Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                PermissionType.NOTIFICATIONS -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                    putExtra(Settings.EXTRA_APP_PACKAGE, appContext.packageName)
                }
            }.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun startForegroundMonitorService(label: String, endsAtEpochMs: Long, strictMode: Boolean) {
        try {
            val serviceIntent = Intent(appContext, FocusMonitorService::class.java).apply {
                action = FocusMonitorService.ACTION_START
                putExtra(FocusMonitorService.EXTRA_LABEL, label)
                putExtra(FocusMonitorService.EXTRA_ENDS_AT_MS, endsAtEpochMs)
                putExtra(FocusMonitorService.EXTRA_STRICT_MODE, strictMode)
            }
            ContextCompat.startForegroundService(appContext, serviceIntent)
        } catch (_: Exception) {
            // Foreground notification failure does not crash session tracking; status reflects notification permission.
        }
    }

    private fun stopForegroundMonitorService() {
        try {
            val serviceIntent = Intent(appContext, FocusMonitorService::class.java).apply {
                action = FocusMonitorService.ACTION_STOP
            }
            appContext.startService(serviceIntent)
        } catch (_: Exception) {
            // Ignore if service was not running.
        }
    }

    private fun hasUsageStatsPermission(): Boolean {
        val appOps = appContext.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                appContext.packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                appContext.packageName
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    private fun isAccessibilityServiceEnabled(): Boolean {
        val expectedComponent = ComponentName(appContext, FocusAccessibilityService::class.java)
        val enabledServices = Settings.Secure.getString(
            appContext.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false

        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(enabledServices)
        while (splitter.hasNext()) {
            val componentStr = splitter.next()
            val parsed = ComponentName.unflattenFromString(componentStr)
            if (parsed == expectedComponent) {
                return true
            }
        }
        return false
    }

    private fun hasNotificationPermission(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }
        return NotificationManagerCompat.from(appContext).areNotificationsEnabled()
    }

    private fun classifyApp(packageName: String, appInfo: ApplicationInfo?): AppCategory {
        val pkg = packageName.lowercase()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && appInfo != null) {
            when (appInfo.category) {
                ApplicationInfo.CATEGORY_GAME -> return AppCategory.GAMES
                ApplicationInfo.CATEGORY_SOCIAL -> return AppCategory.SOCIAL
                ApplicationInfo.CATEGORY_VIDEO -> return AppCategory.VIDEO
                ApplicationInfo.CATEGORY_NEWS -> return AppCategory.NEWS
                ApplicationInfo.CATEGORY_PRODUCTIVITY -> return AppCategory.PRODUCTIVITY
            }
        }
        return when {
            pkg.contains("game") || pkg.contains("supercell") || pkg.contains("roblox") || pkg.contains("minecraft") ->
                AppCategory.GAMES
            pkg.contains("instagram") || pkg.contains("tiktok") || pkg.contains("musically") ||
                pkg.contains("snapchat") || pkg.contains("twitter") || pkg.contains("reddit") ||
                pkg.contains("facebook") || pkg.contains("threads") || pkg.contains("discord") ->
                AppCategory.SOCIAL
            pkg.contains("youtube") || pkg.contains("netflix") || pkg.contains("twitch") ||
                pkg.contains("disney") || pkg.contains("hulu") || pkg.contains("primevideo") ->
                AppCategory.VIDEO
            pkg.contains("chrome") || pkg.contains("browser") || pkg.contains("news") ->
                AppCategory.NEWS
            pkg.contains("docs") || pkg.contains("sheets") || pkg.contains("notion") ||
                pkg.contains("slack") || pkg.contains("calendar") || pkg.contains("drive") ->
                AppCategory.PRODUCTIVITY
            else -> AppCategory.OTHER
        }
    }
}
