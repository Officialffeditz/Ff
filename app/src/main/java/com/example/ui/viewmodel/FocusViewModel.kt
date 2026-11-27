package com.example.ui.viewmodel

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.model.AppCategory
import com.example.data.model.BlockedAppEntity
import com.example.data.model.FocusPreferencesEntity
import com.example.data.model.FocusScheduleEntity
import com.example.data.model.FocusSessionRecord
import com.example.data.model.SessionStatus
import com.example.data.repository.FocusRepository
import com.example.nativebridge.AndroidFocusNativeBridge
import com.example.nativebridge.EnforcementDecision
import com.example.nativebridge.EnforcementSource
import com.example.nativebridge.FocusNativeBridge
import com.example.nativebridge.FocusRuleEvaluator
import com.example.nativebridge.InstalledAppInfo
import com.example.nativebridge.LocalEnforcementRuleSnapshot
import com.example.nativebridge.LocalEnforcementStore
import com.example.nativebridge.MonitoringStatus
import com.example.nativebridge.NativeSessionResult
import com.example.nativebridge.PermissionType
import com.example.nativebridge.SessionEndReason
import com.example.nativebridge.UsageStatsResult
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

data class RuleSelfTestResult(
    val testName: String,
    val passed: Boolean,
    val detail: String
)

class FocusViewModel(
    private val appContext: Context,
    private val repository: FocusRepository,
    private val nativeBridge: FocusNativeBridge,
    private val currentUserId: String
) : ViewModel() {

    val monitoringStatus: StateFlow<MonitoringStatus> = nativeBridge.observeMonitoringStatus()

    val blockedAppsState: StateFlow<UiState<List<BlockedAppEntity>>> =
        repository.observeBlockedApps(currentUserId)
            .map<List<BlockedAppEntity>, UiState<List<BlockedAppEntity>>> { list ->
                val blockedPkgs = list.filter { it.blocked }.map { it.packageName }.toSet()
                val categoryMap = list.associate { it.packageName to it.categoryEnum }
                LocalEnforcementStore.syncBlockedAppsAndCategories(appContext, blockedPkgs, categoryMap)
                nativeBridge.refreshStatus()
                UiState.Success(list)
            }
            .catch { error -> emit(unwrapFirestoreError("blocked apps", error)) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val schedulesState: StateFlow<UiState<List<FocusScheduleEntity>>> =
        repository.observeSchedules(currentUserId)
            .map<List<FocusScheduleEntity>, UiState<List<FocusScheduleEntity>>> { list ->
                LocalEnforcementStore.syncSchedules(appContext, list)
                nativeBridge.refreshStatus()
                UiState.Success(list)
            }
            .catch { error -> emit(unwrapFirestoreError("schedules", error)) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val sessionsState: StateFlow<UiState<List<FocusSessionRecord>>> =
        repository.observeSessions(currentUserId)
            .map<List<FocusSessionRecord>, UiState<List<FocusSessionRecord>>> { UiState.Success(it) }
            .catch { error -> emit(unwrapFirestoreError("focus history", error)) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val preferencesState: StateFlow<FocusPreferencesEntity> =
        repository.observePreferences(currentUserId)
            .map { prefs ->
                val resolved = prefs ?: FocusPreferencesEntity(userId = currentUserId)
                LocalEnforcementStore.syncShieldMessage(appContext, resolved.shieldMessage)
                resolved
            }
            .catch { error ->
                unwrapFirestoreError("preferences", error)
                emit(FocusPreferencesEntity(userId = currentUserId))
            }
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(5000L),
                FocusPreferencesEntity(userId = currentUserId)
            )

    private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppInfo>> = _installedApps.asStateFlow()

    private val _usageStatsState = MutableStateFlow<UsageStatsResult>(UsageStatsResult.PermissionMissing)
    val usageStatsState: StateFlow<UsageStatsResult> = _usageStatsState.asStateFlow()

    private val _remainingSeconds = MutableStateFlow(0L)
    val remainingSeconds: StateFlow<Long> = _remainingSeconds.asStateFlow()

    private val _actionMessage = MutableStateFlow<String?>(null)
    val actionMessage: StateFlow<String?> = _actionMessage.asStateFlow()

    private val _selfTestResults = MutableStateFlow<List<RuleSelfTestResult>>(emptyList())
    val selfTestResults: StateFlow<List<RuleSelfTestResult>> = _selfTestResults.asStateFlow()

    init {
        refreshDeviceTelemetry()
        startSessionTicker()
    }

    fun refreshDeviceTelemetry() {
        viewModelScope.launch {
            val apps = withContext(Dispatchers.IO) { nativeBridge.getInstalledApps() }
            _installedApps.value = apps
            val usage = withContext(Dispatchers.IO) { nativeBridge.getDailyUsageStats() }
            _usageStatsState.value = usage
            nativeBridge.refreshStatus()
        }
    }

    private fun startSessionTicker() {
        viewModelScope.launch {
            while (true) {
                val status = monitoringStatus.value
                val endsAt = status.sessionEndsAtEpochMs
                if (status.activeSessionId != null && endsAt > 0L) {
                    val leftMs = endsAt - System.currentTimeMillis()
                    if (leftMs <= 0L) {
                        _remainingSeconds.value = 0L
                        completeExpiredSession(status.activeSessionId)
                    } else {
                        _remainingSeconds.value = leftMs / 1000L
                    }
                } else {
                    _remainingSeconds.value = 0L
                }
                delay(1000L)
            }
        }
    }

    private suspend fun completeExpiredSession(sessionId: String) {
        val sessions = (sessionsState.value as? UiState.Success)?.data.orEmpty()
        val active = sessions.firstOrNull { it.id == sessionId && it.statusEnum == SessionStatus.ACTIVE }
        val planned = active?.plannedMinutes ?: 25
        val attempts = LocalEnforcementStore.getBlockedAttemptsCount(appContext)
        nativeBridge.endFocusSession(SessionEndReason.TIMER_COMPLETED)
        repository.finishSession(
            userId = currentUserId,
            sessionId = sessionId,
            status = SessionStatus.COMPLETED,
            actualMinutes = planned,
            interventionsCount = attempts,
            endedAtMs = System.currentTimeMillis()
        )
        _actionMessage.value = "Focus session completed ($planned min)."
    }

    fun startFocusSession(label: String, durationMinutes: Int, strictMode: Boolean) {
        viewModelScope.launch {
            val blockedList = (blockedAppsState.value as? UiState.Success)?.data
                ?.filter { it.blocked }
                ?.map { it.packageName }
                ?.toSet()
                ?: emptySet()

            val startedAt = System.currentTimeMillis()
            val createResult = repository.createActiveSession(
                userId = currentUserId,
                label = label,
                plannedMinutes = durationMinutes,
                strictMode = strictMode,
                blockedAppsCount = blockedList.size,
                startedAtMs = startedAt
            )

            createResult.onSuccess { sessionId ->
                when (val nativeResult = nativeBridge.startFocusSession(
                    sessionId = sessionId,
                    label = label.ifBlank { "Deep Focus" },
                    durationMinutes = durationMinutes,
                    strictMode = strictMode,
                    blockedPackages = blockedList
                )) {
                    is NativeSessionResult.Started -> {
                        _remainingSeconds.value = durationMinutes * 60L
                        _actionMessage.value = nativeResult.warningMessage
                            ?: "Focus shield armed for $durationMinutes min."
                    }
                    is NativeSessionResult.Rejected -> {
                        _actionMessage.value = nativeResult.reason
                    }
                    NativeSessionResult.Ended -> Unit
                }
            }.onFailure { err ->
                _actionMessage.value = err.localizedMessage ?: "Failed to start focus session."
            }
        }
    }

    fun stopFocusSessionEarly() {
        viewModelScope.launch {
            val status = monitoringStatus.value
            val activeId = status.activeSessionId ?: return@launch
            val sessions = (sessionsState.value as? UiState.Success)?.data.orEmpty()
            val activeRecord = sessions.firstOrNull { it.id == activeId }
            val startedAt = activeRecord?.startedAtMs ?: System.currentTimeMillis()
            val elapsedMin = ((System.currentTimeMillis() - startedAt) / 60_000L).toInt().coerceAtLeast(0)
            val attempts = LocalEnforcementStore.getBlockedAttemptsCount(appContext)

            nativeBridge.endFocusSession(SessionEndReason.USER_STOPPED)
            _remainingSeconds.value = 0L

            val result = repository.finishSession(
                userId = currentUserId,
                sessionId = activeId,
                status = SessionStatus.CANCELLED,
                actualMinutes = elapsedMin,
                interventionsCount = attempts,
                endedAtMs = System.currentTimeMillis()
            )
            result.onFailure { err ->
                _actionMessage.value = err.localizedMessage ?: "Could not save cancelled session."
            }.onSuccess {
                _actionMessage.value = "Focus session ended early."
            }
        }
    }

    fun toggleAppBlocked(app: InstalledAppInfo, blocked: Boolean) {
        viewModelScope.launch {
            val res = repository.upsertBlockedApp(
                userId = currentUserId,
                packageName = app.packageName,
                appName = app.appName,
                category = app.category,
                blocked = blocked
            )
            res.onFailure { err ->
                _actionMessage.value = err.localizedMessage ?: "Failed to update ${app.appName}."
            }
        }
    }

    fun toggleCategoryBlocked(category: AppCategory, blocked: Boolean) {
        viewModelScope.launch {
            val matching = installedApps.value
                .filter { it.category == category }
                .map { Triple(it.packageName, it.appName, it.category) }
            if (matching.isEmpty()) {
                _actionMessage.value = "No installed apps detected in ${category.displayName}."
                return@launch
            }
            val res = repository.setCategoryBlockedBatch(currentUserId, matching, blocked)
            res.onFailure { err ->
                _actionMessage.value = err.localizedMessage ?: "Failed to update category."
            }
        }
    }

    fun saveSchedule(
        existingId: String?,
        title: String,
        startHour: Int,
        startMinute: Int,
        endHour: Int,
        endMinute: Int,
        daysOfWeek: List<Int>,
        strictMode: Boolean,
        enabled: Boolean,
        targetCategories: List<AppCategory>
    ) {
        viewModelScope.launch {
            val res = repository.saveSchedule(
                userId = currentUserId,
                existingId = existingId,
                title = title,
                startHour = startHour,
                startMinute = startMinute,
                endHour = endHour,
                endMinute = endMinute,
                daysOfWeek = daysOfWeek,
                strictMode = strictMode,
                enabled = enabled,
                targetCategories = targetCategories
            )
            res.onSuccess {
                _actionMessage.value = "Schedule saved and synced to local rule engine."
            }.onFailure { err ->
                _actionMessage.value = err.localizedMessage ?: "Failed to save schedule."
            }
        }
    }

    fun toggleSchedule(scheduleId: String, enabled: Boolean) {
        viewModelScope.launch {
            repository.toggleScheduleEnabled(currentUserId, scheduleId, enabled)
                .onFailure { _actionMessage.value = it.localizedMessage ?: "Failed to toggle schedule." }
        }
    }

    fun deleteSchedule(scheduleId: String) {
        viewModelScope.launch {
            repository.deleteSchedule(currentUserId, scheduleId)
                .onFailure { _actionMessage.value = it.localizedMessage ?: "Failed to delete schedule." }
        }
    }

    fun deleteSessionHistory(sessionId: String) {
        viewModelScope.launch {
            repository.deleteSession(currentUserId, sessionId)
                .onFailure { _actionMessage.value = it.localizedMessage ?: "Failed to delete history entry." }
        }
    }

    fun savePreferences(
        defaultDurationMinutes: Int,
        defaultStrictMode: Boolean,
        cooldownSeconds: Int,
        dailyScreenGoalMinutes: Int,
        shieldMessage: String,
        voiceBriefingEnabled: Boolean
    ) {
        viewModelScope.launch {
            val res = repository.savePreferences(
                userId = currentUserId,
                defaultDurationMinutes = defaultDurationMinutes,
                defaultStrictMode = defaultStrictMode,
                cooldownSeconds = cooldownSeconds,
                dailyScreenGoalMinutes = dailyScreenGoalMinutes,
                shieldMessage = shieldMessage,
                voiceBriefingEnabled = voiceBriefingEnabled
            )
            res.onSuccess {
                _actionMessage.value = "Preferences saved."
            }.onFailure { err ->
                _actionMessage.value = err.localizedMessage ?: "Failed to save preferences."
            }
        }
    }

    fun openPermissionSettings(type: PermissionType) {
        nativeBridge.openPermissionSettings(type).onFailure { err ->
            _actionMessage.value = "Unable to open Android settings: ${err.localizedMessage}"
        }
    }

    fun clearMessage() {
        _actionMessage.value = null
    }

    /**
     * Runs deterministic local tests against FocusRuleEvaluator so users/developers
     * can verify blocking rules without network or Gemini calls.
     */
    fun runRuleEngineSelfTest() {
        val now = 1_760_000_000_000L
        val snapshot = LocalEnforcementRuleSnapshot(
            activeSessionId = "test_sess",
            activeSessionLabel = "Self Test",
            sessionEndsAtEpochMs = now + 600_000L,
            strictMode = true,
            blockedPackages = setOf("com.game.test"),
            blockedCategoriesByPackage = mapOf("com.game.test" to AppCategory.GAMES),
            schedules = emptyList(),
            shieldMessage = "Test shield"
        )

        val d1: EnforcementDecision = FocusRuleEvaluator.evaluateForegroundPackage(
            foregroundPackage = "com.game.test",
            selfPackageName = appContext.packageName,
            snapshot = snapshot,
            nowEpochMs = now
        )
        val d2 = FocusRuleEvaluator.evaluateForegroundPackage(
            foregroundPackage = "com.android.settings",
            selfPackageName = appContext.packageName,
            snapshot = snapshot,
            nowEpochMs = now
        )
        val d3 = FocusRuleEvaluator.evaluateForegroundPackage(
            foregroundPackage = appContext.packageName,
            selfPackageName = appContext.packageName,
            snapshot = snapshot,
            nowEpochMs = now
        )
        val d4 = FocusRuleEvaluator.evaluateForegroundPackage(
            foregroundPackage = "com.game.test",
            selfPackageName = appContext.packageName,
            snapshot = snapshot.copy(activeSessionId = null, sessionEndsAtEpochMs = 0L),
            nowEpochMs = now
        )

        _selfTestResults.value = listOf(
            RuleSelfTestResult(
                "Blocked package intercepted during active session",
                d1.shouldBlock && d1.source == EnforcementSource.MANUAL_SESSION && d1.strictMode,
                d1.reason
            ),
            RuleSelfTestResult(
                "System Settings safety allowlist preserved",
                !d2.shouldBlock,
                d2.reason
            ),
            RuleSelfTestResult(
                "Focuss self-package never blocked",
                !d3.shouldBlock,
                d3.reason
            ),
            RuleSelfTestResult(
                "Idle window permits previously blocked apps",
                !d4.shouldBlock,
                d4.reason
            )
        )
    }

    private fun unwrapFirestoreError(label: String, error: Throwable): UiState.Error {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val rootError = firestoreError ?: error
        Log.w(TAG, "Error observing $label", rootError)
        return UiState.Error(rootError.localizedMessage ?: "Failed to load $label.")
    }

    companion object {
        private const val TAG = "FocusViewModel"

        fun provideFactory(
            appContext: Context,
            repository: FocusRepository,
            currentUserId: String
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                FocusViewModel(
                    appContext = appContext.applicationContext,
                    repository = repository,
                    nativeBridge = AndroidFocusNativeBridge(appContext.applicationContext),
                    currentUserId = currentUserId
                )
            }
        }
    }
}
