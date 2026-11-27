package com.example.nativebridge

import android.content.Context
import android.content.SharedPreferences
import com.example.data.model.AppCategory
import com.example.data.model.FocusScheduleEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Thread-safe local persistence for deterministic on-device enforcement.
 * Read synchronously by FocusAccessibilityService and FocusMonitorService without network calls.
 */
object LocalEnforcementStore {
    private const val PREFS_NAME = "focuss_local_enforcement"
    private const val KEY_ACTIVE_SESSION_ID = "active_session_id"
    private const val KEY_ACTIVE_LABEL = "active_label"
    private const val KEY_SESSION_ENDS_AT = "session_ends_at_ms"
    private const val KEY_STRICT_MODE = "strict_mode"
    private const val KEY_BLOCKED_PACKAGES = "blocked_packages"
    private const val KEY_CATEGORIES_JSON = "categories_json"
    private const val KEY_SCHEDULES_JSON = "schedules_json"
    private const val KEY_SHIELD_MESSAGE = "shield_message"
    private const val KEY_BLOCKED_ATTEMPTS = "blocked_attempts"
    private const val KEY_LAST_PACKAGE = "last_package"
    private const val KEY_LAST_EVAL_MS = "last_eval_ms"

    private val _monitoringStatus = MutableStateFlow(
        MonitoringStatus(
            integrationState = NativeIntegrationState.PERMISSIONS_REQUIRED,
            permissionStatus = NativePermissionStatus(
                usageStatsGranted = false,
                accessibilityServiceEnabled = false,
                notificationsGranted = false,
                sdkInt = android.os.Build.VERSION.SDK_INT
            ),
            activeSessionId = null,
            activeLabel = null,
            activeSource = EnforcementSource.NONE,
            strictMode = false,
            sessionEndsAtEpochMs = 0L,
            lastDetectedPackage = null,
            lastEvaluatedEpochMs = 0L,
            blockedAttemptCount = 0,
            activeScheduleTitle = null,
            diagnosticNote = "Waiting for native bridge initialization."
        )
    )
    val monitoringStatus: StateFlow<MonitoringStatus> = _monitoringStatus.asStateFlow()

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun readSnapshot(context: Context): LocalEnforcementRuleSnapshot {
        val p = prefs(context)
        val sessionId = p.getString(KEY_ACTIVE_SESSION_ID, null)
        val endsAt = p.getLong(KEY_SESSION_ENDS_AT, 0L)
        val activeSessionId = if (sessionId != null && endsAt > System.currentTimeMillis()) sessionId else null
        val blockedSet = p.getStringSet(KEY_BLOCKED_PACKAGES, emptySet())?.toSet() ?: emptySet()
        val categories = parseCategories(p.getString(KEY_CATEGORIES_JSON, null))
        val schedules = parseSchedules(p.getString(KEY_SCHEDULES_JSON, null))

        return LocalEnforcementRuleSnapshot(
            activeSessionId = activeSessionId,
            activeSessionLabel = p.getString(KEY_ACTIVE_LABEL, null),
            sessionEndsAtEpochMs = if (activeSessionId != null) endsAt else 0L,
            strictMode = p.getBoolean(KEY_STRICT_MODE, false),
            blockedPackages = blockedSet,
            blockedCategoriesByPackage = categories,
            schedules = schedules,
            shieldMessage = p.getString(KEY_SHIELD_MESSAGE, "Stay locked in on what matters right now.")
                ?: "Stay locked in on what matters right now."
        )
    }

    fun startManualSession(
        context: Context,
        sessionId: String,
        label: String,
        endsAtEpochMs: Long,
        strictMode: Boolean,
        blockedPackages: Set<String>
    ) {
        prefs(context).edit()
            .putString(KEY_ACTIVE_SESSION_ID, sessionId)
            .putString(KEY_ACTIVE_LABEL, label)
            .putLong(KEY_SESSION_ENDS_AT, endsAtEpochMs)
            .putBoolean(KEY_STRICT_MODE, strictMode)
            .putStringSet(KEY_BLOCKED_PACKAGES, blockedPackages)
            .putInt(KEY_BLOCKED_ATTEMPTS, 0)
            .commit()
    }

    fun endManualSession(context: Context) {
        prefs(context).edit()
            .remove(KEY_ACTIVE_SESSION_ID)
            .remove(KEY_ACTIVE_LABEL)
            .putLong(KEY_SESSION_ENDS_AT, 0L)
            .putBoolean(KEY_STRICT_MODE, false)
            .commit()
    }

    fun syncBlockedAppsAndCategories(
        context: Context,
        blockedPackages: Set<String>,
        categoriesByPackage: Map<String, AppCategory>
    ) {
        val obj = JSONObject()
        categoriesByPackage.forEach { (pkg, cat) -> obj.put(pkg, cat.name) }
        prefs(context).edit()
            .putStringSet(KEY_BLOCKED_PACKAGES, blockedPackages)
            .putString(KEY_CATEGORIES_JSON, obj.toString())
            .apply()
    }

    fun syncSchedules(context: Context, schedules: List<FocusScheduleEntity>) {
        val arr = JSONArray()
        schedules.forEach { s ->
            val obj = JSONObject().apply {
                put("id", s.id)
                put("title", s.title)
                put("startHour", s.startHour)
                put("startMinute", s.startMinute)
                put("endHour", s.endHour)
                put("endMinute", s.endMinute)
                put("strictMode", s.strictMode)
                put("enabled", s.enabled)
                put("daysOfWeek", JSONArray(s.daysOfWeek))
                put("targetCategories", JSONArray(s.targetCategories))
            }
            arr.put(obj)
        }
        prefs(context).edit().putString(KEY_SCHEDULES_JSON, arr.toString()).apply()
    }

    fun syncShieldMessage(context: Context, message: String) {
        if (message.isNotBlank()) {
            prefs(context).edit().putString(KEY_SHIELD_MESSAGE, message).apply()
        }
    }

    fun recordForegroundEvaluation(
        context: Context,
        packageName: String,
        wasBlocked: Boolean
    ): Int {
        val p = prefs(context)
        val currentCount = p.getInt(KEY_BLOCKED_ATTEMPTS, 0)
        val nextCount = if (wasBlocked) currentCount + 1 else currentCount
        p.edit()
            .putString(KEY_LAST_PACKAGE, packageName)
            .putLong(KEY_LAST_EVAL_MS, System.currentTimeMillis())
            .putInt(KEY_BLOCKED_ATTEMPTS, nextCount)
            .apply()
        return nextCount
    }

    fun getBlockedAttemptsCount(context: Context): Int =
        prefs(context).getInt(KEY_BLOCKED_ATTEMPTS, 0)

    fun refreshTelemetry(context: Context, permissionStatus: NativePermissionStatus) {
        val p = prefs(context)
        val snapshot = readSnapshot(context)
        val activeSchedule = FocusRuleEvaluator.findActiveSchedule(snapshot.schedules)
        val hasManual = snapshot.activeSessionId != null
        val isEnforcingWindow = hasManual || activeSchedule != null

        val source = when {
            hasManual -> EnforcementSource.MANUAL_SESSION
            activeSchedule != null -> EnforcementSource.SCHEDULED_WINDOW
            else -> EnforcementSource.NONE
        }

        val state = when {
            isEnforcingWindow && permissionStatus.accessibilityServiceEnabled -> NativeIntegrationState.ACTIVE_ENFORCING
            else -> permissionStatus.integrationState
        }

        val note = when {
            !permissionStatus.accessibilityServiceEnabled && !permissionStatus.usageStatsGranted ->
                "App blocking and daily usage insights are inactive. Grant Usage Access and Accessibility Service in Setup."
            !permissionStatus.accessibilityServiceEnabled ->
                "Usage stats active, but foreground app blocking requires the Focuss Accessibility Service."
            !permissionStatus.usageStatsGranted ->
                "Accessibility shield armed, but Daily Usage Stats require Usage Access permission."
            isEnforcingWindow ->
                "Deterministic local enforcement active (${source.name.lowercase().replace('_', ' ')})."
            else ->
                "All core Android permissions granted. Shield arms automatically when a session or schedule starts."
        }

        _monitoringStatus.value = MonitoringStatus(
            integrationState = state,
            permissionStatus = permissionStatus,
            activeSessionId = snapshot.activeSessionId,
            activeLabel = snapshot.activeSessionLabel,
            activeSource = source,
            strictMode = if (hasManual) snapshot.strictMode else (activeSchedule?.strictMode ?: false),
            sessionEndsAtEpochMs = snapshot.sessionEndsAtEpochMs,
            lastDetectedPackage = p.getString(KEY_LAST_PACKAGE, null),
            lastEvaluatedEpochMs = p.getLong(KEY_LAST_EVAL_MS, 0L),
            blockedAttemptCount = p.getInt(KEY_BLOCKED_ATTEMPTS, 0),
            activeScheduleTitle = activeSchedule?.title,
            diagnosticNote = note
        )
    }

    private fun parseCategories(raw: String?): Map<String, AppCategory> {
        if (raw.isNullOrBlank()) return emptyMap()
        return try {
            val obj = JSONObject(raw)
            val result = mutableMapOf<String, AppCategory>()
            obj.keys().forEach { key ->
                result[key] = AppCategory.fromRaw(obj.optString(key))
            }
            result
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun parseSchedules(raw: String?): List<FocusScheduleEntity> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val daysArr = obj.optJSONArray("daysOfWeek") ?: JSONArray()
                    val days = (0 until daysArr.length()).map { daysArr.getInt(it) }
                    val catsArr = obj.optJSONArray("targetCategories") ?: JSONArray()
                    val cats = (0 until catsArr.length()).map { catsArr.getString(it) }
                    add(
                        FocusScheduleEntity(
                            id = obj.optString("id"),
                            title = obj.optString("title"),
                            startHour = obj.optInt("startHour"),
                            startMinute = obj.optInt("startMinute"),
                            endHour = obj.optInt("endHour"),
                            endMinute = obj.optInt("endMinute"),
                            daysOfWeek = days,
                            strictMode = obj.optBoolean("strictMode"),
                            enabled = obj.optBoolean("enabled"),
                            targetCategories = cats
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
