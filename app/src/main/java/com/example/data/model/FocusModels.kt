package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class AppCategory(val displayName: String) {
    GAMES("Games"),
    SOCIAL("Social"),
    VIDEO("Video & Streaming"),
    NEWS("News & Browsing"),
    PRODUCTIVITY("Productivity"),
    OTHER("Other");

    companion object {
        fun fromRaw(raw: String?): AppCategory =
            entries.firstOrNull { it.name == raw } ?: OTHER
    }
}

enum class SessionStatus {
    ACTIVE,
    COMPLETED,
    CANCELLED;

    companion object {
        fun fromRaw(raw: String?): SessionStatus =
            entries.firstOrNull { it.name == raw } ?: COMPLETED
    }
}

@Keep
@IgnoreExtraProperties
data class BlockedAppEntity(
    @DocumentId val id: String = "",
    val userId: String = "",
    val packageName: String = "",
    val appName: String = "",
    val category: String = AppCategory.OTHER.name,
    val blocked: Boolean = true,
    val dailyLimitMinutes: Int = 0,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val categoryEnum: AppCategory
        get() = AppCategory.fromRaw(category)

    companion object {
        fun docIdForPackage(packageName: String): String {
            val sanitized = packageName.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
            return sanitized.take(120).ifBlank { "app_unknown" }
        }
    }
}

@Keep
@IgnoreExtraProperties
data class FocusScheduleEntity(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val startHour: Int = 9,
    val startMinute: Int = 0,
    val endHour: Int = 12,
    val endMinute: Int = 0,
    val daysOfWeek: List<Int> = listOf(1, 2, 3, 4, 5),
    val strictMode: Boolean = true,
    val enabled: Boolean = true,
    val targetCategories: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FocusSessionRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val label: String = "",
    val plannedMinutes: Int = 25,
    val actualMinutes: Int = 0,
    val strictMode: Boolean = true,
    val status: String = SessionStatus.ACTIVE.name,
    val blockedAppsCount: Int = 0,
    val interventionsCount: Int = 0,
    val startedAtMs: Long = 0L,
    val endedAtMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val statusEnum: SessionStatus
        get() = SessionStatus.fromRaw(status)
}

@Keep
@IgnoreExtraProperties
data class FocusPreferencesEntity(
    @DocumentId val id: String = "",
    val userId: String = "",
    val defaultDurationMinutes: Int = 25,
    val defaultStrictMode: Boolean = true,
    val cooldownSeconds: Int = 15,
    val dailyScreenGoalMinutes: Int = 120,
    val shieldMessage: String = "Stay locked in on what matters right now.",
    val voiceBriefingEnabled: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)
