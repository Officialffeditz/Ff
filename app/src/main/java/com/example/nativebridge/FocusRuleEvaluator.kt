package com.example.nativebridge

import com.example.data.model.AppCategory
import com.example.data.model.FocusScheduleEntity
import java.util.Calendar

data class LocalEnforcementRuleSnapshot(
    val activeSessionId: String?,
    val activeSessionLabel: String?,
    val sessionEndsAtEpochMs: Long,
    val strictMode: Boolean,
    val blockedPackages: Set<String>,
    val blockedCategoriesByPackage: Map<String, AppCategory>,
    val schedules: List<FocusScheduleEntity>,
    val shieldMessage: String
)

data class EnforcementDecision(
    val shouldBlock: Boolean,
    val source: EnforcementSource,
    val strictMode: Boolean,
    val matchedScheduleTitle: String?,
    val reason: String
)

/**
 * Pure, deterministic, zero-network rule evaluator for Focuss.
 * Enforcement decisions run strictly locally and never depend on Gemini API calls or network I/O.
 */
object FocusRuleEvaluator {

    private val protectedSystemPackages = setOf(
        "com.android.settings",
        "com.android.systemui",
        "com.android.phone",
        "com.android.dialer",
        "com.google.android.dialer",
        "com.android.emergency",
        "com.google.android.packageinstaller",
        "com.android.packageinstaller"
    )

    fun evaluateForegroundPackage(
        foregroundPackage: String,
        selfPackageName: String,
        snapshot: LocalEnforcementRuleSnapshot,
        nowEpochMs: Long = System.currentTimeMillis()
    ): EnforcementDecision {
        if (foregroundPackage.isBlank()) {
            return EnforcementDecision(false, EnforcementSource.NONE, false, null, "Empty package")
        }
        if (foregroundPackage == selfPackageName || foregroundPackage in protectedSystemPackages) {
            return EnforcementDecision(false, EnforcementSource.NONE, false, null, "Protected system/self package")
        }

        val isManualSessionActive = snapshot.activeSessionId != null && snapshot.sessionEndsAtEpochMs > nowEpochMs
        val activeSchedule = findActiveSchedule(snapshot.schedules, nowEpochMs)

        if (!isManualSessionActive && activeSchedule == null) {
            return EnforcementDecision(false, EnforcementSource.NONE, false, null, "No active session or schedule")
        }

        val isExplicitlyBlocked = foregroundPackage in snapshot.blockedPackages
        val packageCategory = snapshot.blockedCategoriesByPackage[foregroundPackage]
        val isCategoryMatchedBySchedule = activeSchedule != null &&
            activeSchedule.targetCategories.isNotEmpty() &&
            packageCategory != null &&
            packageCategory.name in activeSchedule.targetCategories

        val shouldBlock = when {
            isManualSessionActive -> isExplicitlyBlocked
            activeSchedule != null -> isExplicitlyBlocked || isCategoryMatchedBySchedule
            else -> false
        }

        if (!shouldBlock) {
            return EnforcementDecision(
                shouldBlock = false,
                source = if (isManualSessionActive) EnforcementSource.MANUAL_SESSION else EnforcementSource.SCHEDULED_WINDOW,
                strictMode = if (isManualSessionActive) snapshot.strictMode else (activeSchedule?.strictMode ?: false),
                matchedScheduleTitle = activeSchedule?.title,
                reason = "Package $foregroundPackage is allowed"
            )
        }

        return if (isManualSessionActive) {
            EnforcementDecision(
                shouldBlock = true,
                source = EnforcementSource.MANUAL_SESSION,
                strictMode = snapshot.strictMode,
                matchedScheduleTitle = null,
                reason = "Blocked during manual focus session (${snapshot.activeSessionLabel ?: "Focus"})"
            )
        } else {
            EnforcementDecision(
                shouldBlock = true,
                source = EnforcementSource.SCHEDULED_WINDOW,
                strictMode = activeSchedule?.strictMode ?: false,
                matchedScheduleTitle = activeSchedule?.title,
                reason = "Blocked by schedule '${activeSchedule?.title}'"
            )
        }
    }

    fun findActiveSchedule(
        schedules: List<FocusScheduleEntity>,
        nowEpochMs: Long = System.currentTimeMillis()
    ): FocusScheduleEntity? {
        if (schedules.isEmpty()) return null
        val calendar = Calendar.getInstance().apply { timeInMillis = nowEpochMs }
        val isoDay = when (calendar.get(Calendar.DAY_OF_WEEK)) {
            Calendar.MONDAY -> 1
            Calendar.TUESDAY -> 2
            Calendar.WEDNESDAY -> 3
            Calendar.THURSDAY -> 4
            Calendar.FRIDAY -> 5
            Calendar.SATURDAY -> 6
            Calendar.SUNDAY -> 7
            else -> 1
        }
        val minuteOfDay = calendar.get(Calendar.HOUR_OF_DAY) * 60 + calendar.get(Calendar.MINUTE)

        return schedules.firstOrNull { schedule ->
            if (!schedule.enabled) return@firstOrNull false
            if (isoDay !in schedule.daysOfWeek) return@firstOrNull false

            val startMin = schedule.startHour * 60 + schedule.startMinute
            val endMin = schedule.endHour * 60 + schedule.endMinute

            if (startMin <= endMin) {
                minuteOfDay in startMin until endMin
            } else {
                // Overnight window (e.g., 22:00 -> 06:00)
                minuteOfDay >= startMin || minuteOfDay < endMin
            }
        }
    }

    fun formatDurationMs(durationMs: Long): String {
        val totalMinutes = (durationMs / 60_000L).coerceAtLeast(0L)
        val hours = totalMinutes / 60L
        val mins = totalMinutes % 60L
        return when {
            hours > 0 -> "${hours}h ${mins}m"
            totalMinutes > 0 -> "${mins}m"
            durationMs > 0 -> "<1m"
            else -> "0m"
        }
    }
}
