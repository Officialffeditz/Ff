package com.example.nativebridge

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent

/**
 * Deterministic Android AccessibilityService that monitors foreground window switches
 * (TYPE_WINDOW_STATE_CHANGED) locally with zero network or Gemini calls.
 * Requires explicit user consent in Android Accessibility Settings.
 */
class FocusAccessibilityService : AccessibilityService() {

    private var lastBlockedPackage: String? = null
    private var lastBlockedDispatchMs: Long = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        LocalEnforcementStore.refreshTelemetry(
            this,
            AndroidFocusNativeBridge(this).getPermissionStatus()
        )
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val foregroundPkg = event.packageName?.toString() ?: return

        val snapshot = LocalEnforcementStore.readSnapshot(this)
        val decision = FocusRuleEvaluator.evaluateForegroundPackage(
            foregroundPackage = foregroundPkg,
            selfPackageName = packageName,
            snapshot = snapshot
        )

        val now = System.currentTimeMillis()
        if (decision.shouldBlock) {
            // Debounce duplicate window transition events within 900ms for the same package
            if (foregroundPkg == lastBlockedPackage && now - lastBlockedDispatchMs < 900L) {
                return
            }
            lastBlockedPackage = foregroundPkg
            lastBlockedDispatchMs = now
            LocalEnforcementStore.recordForegroundEvaluation(this, foregroundPkg, wasBlocked = true)

            val shieldIntent = Intent(this, BlockedInterventionActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
                putExtra(BlockedInterventionActivity.EXTRA_BLOCKED_PACKAGE, foregroundPkg)
                putExtra(BlockedInterventionActivity.EXTRA_REASON, decision.reason)
                putExtra(BlockedInterventionActivity.EXTRA_SHIELD_MESSAGE, snapshot.shieldMessage)
                putExtra(BlockedInterventionActivity.EXTRA_STRICT_MODE, decision.strictMode)
                putExtra(BlockedInterventionActivity.EXTRA_ENDS_AT_MS, snapshot.sessionEndsAtEpochMs)
            }
            startActivity(shieldIntent)
        } else {
            LocalEnforcementStore.recordForegroundEvaluation(this, foregroundPkg, wasBlocked = false)
        }
    }

    override fun onInterrupt() {
        // Required override; deterministic state remains safely persisted in LocalEnforcementStore.
    }
}
