package com.example

import com.example.data.model.AppCategory
import com.example.data.model.FocusScheduleEntity
import com.example.nativebridge.EnforcementSource
import com.example.nativebridge.FocusRuleEvaluator
import com.example.nativebridge.LocalEnforcementRuleSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class FocusRuleEvaluatorTest {

    @Test
    fun `manual focus session blocks selected package and permits allowed packages`() {
        val now = 1_760_000_000_000L
        val snapshot = LocalEnforcementRuleSnapshot(
            activeSessionId = "session_1",
            activeSessionLabel = "Deep Coding",
            sessionEndsAtEpochMs = now + 15 * 60_000L,
            strictMode = true,
            blockedPackages = setOf("com.zhiliaoapp.musically", "com.supercell.clashroyale"),
            blockedCategoriesByPackage = mapOf(
                "com.zhiliaoapp.musically" to AppCategory.SOCIAL,
                "com.supercell.clashroyale" to AppCategory.GAMES
            ),
            schedules = emptyList(),
            shieldMessage = "Stay focused"
        )

        val blockedDecision = FocusRuleEvaluator.evaluateForegroundPackage(
            foregroundPackage = "com.supercell.clashroyale",
            selfPackageName = "com.aistudio.focuss.kvnrtx",
            snapshot = snapshot,
            nowEpochMs = now
        )
        assertTrue(blockedDecision.shouldBlock)
        assertEquals(EnforcementSource.MANUAL_SESSION, blockedDecision.source)
        assertTrue(blockedDecision.strictMode)

        val allowedDecision = FocusRuleEvaluator.evaluateForegroundPackage(
            foregroundPackage = "com.google.android.apps.docs",
            selfPackageName = "com.aistudio.focuss.kvnrtx",
            snapshot = snapshot,
            nowEpochMs = now
        )
        assertFalse(allowedDecision.shouldBlock)
    }

    @Test
    fun `protected system packages and self package are never blocked`() {
        val now = 1_760_000_000_000L
        val snapshot = LocalEnforcementRuleSnapshot(
            activeSessionId = "session_1",
            activeSessionLabel = "Strict",
            sessionEndsAtEpochMs = now + 60_000L,
            strictMode = true,
            blockedPackages = setOf("com.android.settings", "com.aistudio.focuss.kvnrtx"),
            blockedCategoriesByPackage = emptyMap(),
            schedules = emptyList(),
            shieldMessage = "Stay focused"
        )

        assertFalse(
            FocusRuleEvaluator.evaluateForegroundPackage(
                "com.android.settings",
                "com.aistudio.focuss.kvnrtx",
                snapshot,
                now
            ).shouldBlock
        )
        assertFalse(
            FocusRuleEvaluator.evaluateForegroundPackage(
                "com.aistudio.focuss.kvnrtx",
                "com.aistudio.focuss.kvnrtx",
                snapshot,
                now
            ).shouldBlock
        )
    }

    @Test
    fun `active schedule blocks apps matching target categories deterministically`() {
        val cal = Calendar.getInstance().apply {
            set(2026, Calendar.THURSDAY, 19, 10, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val isoDay = when (cal.get(Calendar.DAY_OF_WEEK)) {
            Calendar.MONDAY -> 1
            Calendar.TUESDAY -> 2
            Calendar.WEDNESDAY -> 3
            Calendar.THURSDAY -> 4
            Calendar.FRIDAY -> 5
            Calendar.SATURDAY -> 6
            else -> 7
        }
        val schedule = FocusScheduleEntity(
            id = "sched_morning",
            title = "Morning Block",
            startHour = 9,
            startMinute = 0,
            endHour = 12,
            endMinute = 0,
            daysOfWeek = listOf(isoDay),
            strictMode = true,
            enabled = true,
            targetCategories = listOf(AppCategory.GAMES.name)
        )
        val snapshot = LocalEnforcementRuleSnapshot(
            activeSessionId = null,
            activeSessionLabel = null,
            sessionEndsAtEpochMs = 0L,
            strictMode = false,
            blockedPackages = emptySet(),
            blockedCategoriesByPackage = mapOf("com.mojang.minecraftpe" to AppCategory.GAMES),
            schedules = listOf(schedule),
            shieldMessage = "Morning focus window"
        )

        val decision = FocusRuleEvaluator.evaluateForegroundPackage(
            foregroundPackage = "com.mojang.minecraftpe",
            selfPackageName = "com.aistudio.focuss.kvnrtx",
            snapshot = snapshot,
            nowEpochMs = cal.timeInMillis
        )
        assertTrue(decision.shouldBlock)
        assertEquals(EnforcementSource.SCHEDULED_WINDOW, decision.source)
        assertEquals("Morning Block", decision.matchedScheduleTitle)
    }
}
