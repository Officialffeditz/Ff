package com.example

import android.app.AppOpsManager
import android.content.ComponentName
import android.content.Context
import android.os.Process
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.example.nativebridge.AndroidFocusNativeBridge
import com.example.nativebridge.FocusAccessibilityService
import com.example.nativebridge.NativeIntegrationState
import com.example.nativebridge.UsageStatsResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Focuss", appName)
    }

    @Test
    fun `native bridge reports honest unconfigured state without permissions`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        Shadows.shadowOf(appOps).setMode(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            context.packageName,
            AppOpsManager.MODE_IGNORED
        )

        val bridge = AndroidFocusNativeBridge(context)
        val perms = bridge.getPermissionStatus()
        assertFalse(perms.accessibilityServiceEnabled)
        assertFalse(perms.usageStatsGranted)
        assertEquals(NativeIntegrationState.PERMISSIONS_REQUIRED, perms.integrationState)
        assertTrue(bridge.getDailyUsageStats() is UsageStatsResult.PermissionMissing)
    }

    @Test
    fun `native bridge reports ready state when both usage stats and accessibility are enabled`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        Shadows.shadowOf(appOps).setMode(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            context.packageName,
            AppOpsManager.MODE_ALLOWED
        )
        val component = ComponentName(context, FocusAccessibilityService::class.java)
        Settings.Secure.putString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            component.flattenToString()
        )

        val bridge = AndroidFocusNativeBridge(context)
        val perms = bridge.getPermissionStatus()
        assertTrue(perms.accessibilityServiceEnabled)
        assertTrue(perms.usageStatsGranted)
        assertEquals(NativeIntegrationState.READY_TO_ENFORCE, perms.integrationState)
    }
}
