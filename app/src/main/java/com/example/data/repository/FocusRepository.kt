package com.example.data.repository

import com.example.data.model.AppCategory
import com.example.data.model.BlockedAppEntity
import com.example.data.model.FocusPreferencesEntity
import com.example.data.model.FocusScheduleEntity
import com.example.data.model.FocusSessionRecord
import com.example.data.model.SessionStatus
import com.example.firebase.OperationType
import com.example.firebase.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class FocusRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Focuss data.")

    fun observeBlockedApps(userId: String): Flow<List<BlockedAppEntity>> = flow {
        val uid = requireUserId()
        require(uid == userId) { "User mismatch while observing blocked apps." }
        val path = "users/$uid/blocked_apps"
        emitAll(
            db.collection("users").document(uid).collection("blocked_apps")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        BlockedAppEntity::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.appName.lowercase() }
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeSchedules(userId: String): Flow<List<FocusScheduleEntity>> = flow {
        val uid = requireUserId()
        require(uid == userId) { "User mismatch while observing schedules." }
        val path = "users/$uid/schedules"
        emitAll(
            db.collection("users").document(uid).collection("schedules")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        FocusScheduleEntity::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedWith(compareBy({ it.startHour }, { it.startMinute }))
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observeSessions(userId: String): Flow<List<FocusSessionRecord>> = flow {
        val uid = requireUserId()
        require(uid == userId) { "User mismatch while observing sessions." }
        val path = "users/$uid/sessions"
        emitAll(
            db.collection("users").document(uid).collection("sessions")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        FocusSessionRecord::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.startedAtMs }
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, path, uid)
                    throw error
                }
        )
    }

    fun observePreferences(userId: String): Flow<FocusPreferencesEntity?> = flow {
        val uid = requireUserId()
        require(uid == userId) { "User mismatch while observing preferences." }
        val path = "users/$uid/preferences/main"
        emitAll(
            db.collection("users").document(uid).collection("preferences").document("main")
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            FocusPreferencesEntity::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else null
                }
                .catch { error ->
                    handleFlowError(error, OperationType.GET, path, uid)
                    throw error
                }
        )
    }

    suspend fun upsertBlockedApp(
        userId: String,
        packageName: String,
        appName: String,
        category: AppCategory,
        blocked: Boolean,
        dailyLimitMinutes: Int = 0
    ): Result<Unit> {
        val docId = BlockedAppEntity.docIdForPackage(packageName)
        val path = "users/$userId/blocked_apps/$docId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Signed-in user changed; refusing write." }
            val safePkg = packageName.trim().take(160)
            val safeName = appName.trim().take(100).ifBlank { safePkg }
            val safeLimit = dailyLimitMinutes.coerceIn(0, 1440)
            val docRef = db.collection("users").document(uid).collection("blocked_apps").document(docId)
            val existingSnap = docRef.get().await()
            if (existingSnap.exists()) {
                docRef.update(
                    mapOf(
                        "appName" to safeName,
                        "category" to category.name,
                        "blocked" to blocked,
                        "dailyLimitMinutes" to safeLimit,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "packageName" to safePkg,
                        "appName" to safeName,
                        "category" to category.name,
                        "blocked" to blocked,
                        "dailyLimitMinutes" to safeLimit,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun setCategoryBlockedBatch(
        userId: String,
        appsInCategory: List<Triple<String, String, AppCategory>>,
        blocked: Boolean
    ): Result<Unit> {
        val path = "users/$userId/blocked_apps"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            for ((pkg, name, cat) in appsInCategory) {
                val res = upsertBlockedApp(uid, pkg, name, cat, blocked)
                if (res.isFailure) return res
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun saveSchedule(
        userId: String,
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
    ): Result<Unit> {
        val path = "users/$userId/schedules"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            val safeTitle = title.trim().take(80).ifBlank { "Focus Window" }
            val safeDays = daysOfWeek.filter { it in 1..7 }.distinct().sorted().ifEmpty { listOf(1, 2, 3, 4, 5) }
            val safeCats = targetCategories.map { it.name }.distinct().take(6)

            val colRef = db.collection("users").document(uid).collection("schedules")
            if (existingId.isNullOrBlank()) {
                val docRef = colRef.document()
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "title" to safeTitle,
                        "startHour" to startHour.coerceIn(0, 23),
                        "startMinute" to startMinute.coerceIn(0, 59),
                        "endHour" to endHour.coerceIn(0, 23),
                        "endMinute" to endMinute.coerceIn(0, 59),
                        "daysOfWeek" to safeDays,
                        "strictMode" to strictMode,
                        "enabled" to enabled,
                        "targetCategories" to safeCats,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                colRef.document(existingId).update(
                    mapOf(
                        "title" to safeTitle,
                        "startHour" to startHour.coerceIn(0, 23),
                        "startMinute" to startMinute.coerceIn(0, 59),
                        "endHour" to endHour.coerceIn(0, 23),
                        "endMinute" to endMinute.coerceIn(0, 59),
                        "daysOfWeek" to safeDays,
                        "strictMode" to strictMode,
                        "enabled" to enabled,
                        "targetCategories" to safeCats,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleScheduleEnabled(userId: String, scheduleId: String, enabled: Boolean): Result<Unit> {
        val path = "users/$userId/schedules/$scheduleId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            db.collection("users").document(uid).collection("schedules").document(scheduleId)
                .update(
                    mapOf(
                        "enabled" to enabled,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteSchedule(userId: String, scheduleId: String): Result<Unit> {
        val path = "users/$userId/schedules/$scheduleId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            db.collection("users").document(uid).collection("schedules").document(scheduleId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun createActiveSession(
        userId: String,
        label: String,
        plannedMinutes: Int,
        strictMode: Boolean,
        blockedAppsCount: Int,
        startedAtMs: Long
    ): Result<String> {
        val path = "users/$userId/sessions"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            val docRef = db.collection("users").document(uid).collection("sessions").document()
            val safeLabel = label.trim().take(80).ifBlank { "Deep Focus" }
            docRef.set(
                mapOf(
                    "userId" to uid,
                    "label" to safeLabel,
                    "plannedMinutes" to plannedMinutes.coerceIn(1, 720),
                    "actualMinutes" to 0,
                    "strictMode" to strictMode,
                    "status" to SessionStatus.ACTIVE.name,
                    "blockedAppsCount" to blockedAppsCount.coerceIn(0, 500),
                    "interventionsCount" to 0,
                    "startedAtMs" to startedAtMs.coerceAtLeast(1L),
                    "endedAtMs" to 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun finishSession(
        userId: String,
        sessionId: String,
        status: SessionStatus,
        actualMinutes: Int,
        interventionsCount: Int,
        endedAtMs: Long
    ): Result<Unit> {
        val path = "users/$userId/sessions/$sessionId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            require(status == SessionStatus.COMPLETED || status == SessionStatus.CANCELLED)
            db.collection("users").document(uid).collection("sessions").document(sessionId)
                .update(
                    mapOf(
                        "status" to status.name,
                        "actualMinutes" to actualMinutes.coerceIn(0, 720),
                        "interventionsCount" to interventionsCount.coerceIn(0, 10000),
                        "endedAtMs" to endedAtMs.coerceAtLeast(0L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteSession(userId: String, sessionId: String): Result<Unit> {
        val path = "users/$userId/sessions/$sessionId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            db.collection("users").document(uid).collection("sessions").document(sessionId)
                .delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun savePreferences(
        userId: String,
        defaultDurationMinutes: Int,
        defaultStrictMode: Boolean,
        cooldownSeconds: Int,
        dailyScreenGoalMinutes: Int,
        shieldMessage: String,
        voiceBriefingEnabled: Boolean
    ): Result<Unit> {
        val path = "users/$userId/preferences/main"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            val docRef = db.collection("users").document(uid).collection("preferences").document("main")
            val safeDuration = defaultDurationMinutes.coerceIn(5, 240)
            val safeCooldown = cooldownSeconds.coerceIn(5, 60)
            val safeGoal = dailyScreenGoalMinutes.coerceIn(15, 720)
            val safeMessage = shieldMessage.trim().take(200).ifBlank { "Stay locked in on what matters right now." }

            val existingSnap = docRef.get().await()
            if (existingSnap.exists()) {
                docRef.update(
                    mapOf(
                        "defaultDurationMinutes" to safeDuration,
                        "defaultStrictMode" to defaultStrictMode,
                        "cooldownSeconds" to safeCooldown,
                        "dailyScreenGoalMinutes" to safeGoal,
                        "shieldMessage" to safeMessage,
                        "voiceBriefingEnabled" to voiceBriefingEnabled,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "defaultDurationMinutes" to safeDuration,
                        "defaultStrictMode" to defaultStrictMode,
                        "cooldownSeconds" to safeCooldown,
                        "dailyScreenGoalMinutes" to safeGoal,
                        "shieldMessage" to safeMessage,
                        "voiceBriefingEnabled" to voiceBriefingEnabled,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    private fun handleFlowError(
        error: Throwable,
        operationType: OperationType,
        path: String,
        uid: String
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, operationType, path)
        }
    }
}
