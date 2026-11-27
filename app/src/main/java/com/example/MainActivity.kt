package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.data.repository.FocusRepository
import com.example.firebase.configureAppCheck
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.signOutUser
import com.example.ui.screens.AppsScreen
import com.example.ui.screens.CoachStudioScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.SchedulesScreen
import com.example.ui.screens.SettingsAndIntegrationScreen
import com.example.ui.screens.StatsAndHistoryScreen
import com.example.ui.theme.FocussTheme
import com.example.ui.viewmodel.AiStudioViewModel
import com.example.ui.viewmodel.FocusViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

const val ROUTE_DASHBOARD = "dashboard"
const val ROUTE_APPS = "apps"
const val ROUTE_INSIGHTS = "insights"
const val ROUTE_SCHEDULES = "schedules"
const val ROUTE_STUDIO = "studio"
const val ROUTE_SETTINGS = "settings"

private data class FocussNavItem(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val focussNavItems = listOf(
    FocussNavItem(ROUTE_DASHBOARD, R.string.nav_dashboard, Icons.Filled.Shield, Icons.Outlined.Shield),
    FocussNavItem(ROUTE_APPS, R.string.nav_apps, Icons.Filled.Apps, Icons.Outlined.Apps),
    FocussNavItem(ROUTE_INSIGHTS, R.string.nav_insights, Icons.Filled.BarChart, Icons.Outlined.BarChart),
    FocussNavItem(ROUTE_SCHEDULES, R.string.nav_schedules, Icons.Filled.Schedule, Icons.Outlined.Schedule),
    FocussNavItem(ROUTE_STUDIO, R.string.nav_studio, Icons.Filled.AutoAwesome, Icons.Outlined.AutoAwesome),
    FocussNavItem(ROUTE_SETTINGS, R.string.nav_settings, Icons.Filled.Settings, Icons.Outlined.Settings)
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check before rendering Compose UI or ViewModels
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            FocussTheme {
                FocussAppNavigation()
            }
        }
    }
}

private fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

@Composable
fun FocussAppNavigation(auth: FirebaseAuth = Firebase.auth) {
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val user = currentUser

    if (user == null) {
        AuthScreen(onAuthSuccess = { })
    } else {
        key(user.uid) {
            FocussMainScaffold(
                currentUserId = user.uid,
                userEmail = user.email
            )
        }
    }
}

@Composable
private fun FocussMainScaffold(
    currentUserId: String,
    userEmail: String?
) {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val focusViewModel: FocusViewModel = viewModel(
        key = currentUserId,
        factory = remember(currentUserId) {
            val dbId = appContext.getString(R.string.firestore_database_id)
            val db = FirebaseFirestore.getInstance(dbId)
            FocusViewModel.provideFactory(appContext, FocusRepository(db), currentUserId)
        }
    )

    val aiViewModel: AiStudioViewModel = viewModel(
        key = "ai_$currentUserId",
        factory = remember { AiStudioViewModel.provideFactory() }
    )

    // Refresh native Android permission & usage telemetry whenever user returns from System Settings
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                focusViewModel.refreshDeviceTelemetry()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val monitoringStatus by focusViewModel.monitoringStatus.collectAsStateWithLifecycle()
    val remainingSeconds by focusViewModel.remainingSeconds.collectAsStateWithLifecycle()
    val blockedAppsState by focusViewModel.blockedAppsState.collectAsStateWithLifecycle()
    val schedulesState by focusViewModel.schedulesState.collectAsStateWithLifecycle()
    val sessionsState by focusViewModel.sessionsState.collectAsStateWithLifecycle()
    val preferences by focusViewModel.preferencesState.collectAsStateWithLifecycle()
    val installedApps by focusViewModel.installedApps.collectAsStateWithLifecycle()
    val usageStatsState by focusViewModel.usageStatsState.collectAsStateWithLifecycle()
    val actionMessage by focusViewModel.actionMessage.collectAsStateWithLifecycle()
    val selfTestResults by focusViewModel.selfTestResults.collectAsStateWithLifecycle()

    val selectedTier by aiViewModel.selectedTier.collectAsStateWithLifecycle()
    val chatMessages by aiViewModel.messages.collectAsStateWithLifecycle()
    val isChatStreaming by aiViewModel.isChatStreaming.collectAsStateWithLifecycle()
    val chatError by aiViewModel.chatError.collectAsStateWithLifecycle()
    val selectedVoice by aiViewModel.selectedVoice.collectAsStateWithLifecycle()
    val ttsState by aiViewModel.ttsState.collectAsStateWithLifecycle()
    val selectedResolution by aiViewModel.selectedResolution.collectAsStateWithLifecycle()
    val imageState by aiViewModel.imageState.collectAsStateWithLifecycle()

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: ROUTE_DASHBOARD

    val navigateTo: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 720.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (!useRail) {
                    NavigationBar {
                        focussNavItems.forEach { item ->
                            val selected = currentRoute == item.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTo(item.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = stringResource(item.labelRes)
                                    )
                                },
                                label = { Text(stringResource(item.labelRes)) },
                                modifier = Modifier.testTag("nav_${item.route}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail {
                        focussNavItems.forEach { item ->
                            val selected = currentRoute == item.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTo(item.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = stringResource(item.labelRes)
                                    )
                                },
                                label = { Text(stringResource(item.labelRes)) },
                                modifier = Modifier.testTag("rail_${item.route}")
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = ROUTE_DASHBOARD,
                    modifier = Modifier.fillMaxSize()
                ) {
                    composable(ROUTE_DASHBOARD) {
                        DashboardScreen(
                            monitoringStatus = monitoringStatus,
                            remainingSeconds = remainingSeconds,
                            blockedAppsState = blockedAppsState,
                            preferences = preferences,
                            actionMessage = actionMessage,
                            onStartSession = focusViewModel::startFocusSession,
                            onStopSession = focusViewModel::stopFocusSessionEarly,
                            onRefreshPermissions = focusViewModel::refreshDeviceTelemetry,
                            onNavigateToApps = { navigateTo(ROUTE_APPS) },
                            onNavigateToSetup = { navigateTo(ROUTE_SETTINGS) },
                            onDismissMessage = focusViewModel::clearMessage
                        )
                    }
                    composable(ROUTE_APPS) {
                        AppsScreen(
                            installedApps = installedApps,
                            blockedAppsState = blockedAppsState,
                            usageStatsState = usageStatsState,
                            onToggleApp = focusViewModel::toggleAppBlocked,
                            onToggleCategory = focusViewModel::toggleCategoryBlocked,
                            onRefreshApps = focusViewModel::refreshDeviceTelemetry
                        )
                    }
                    composable(ROUTE_INSIGHTS) {
                        StatsAndHistoryScreen(
                            usageStatsState = usageStatsState,
                            sessionsState = sessionsState,
                            preferences = preferences,
                            onRefreshUsage = focusViewModel::refreshDeviceTelemetry,
                            onOpenPermissionSettings = focusViewModel::openPermissionSettings,
                            onDeleteSession = focusViewModel::deleteSessionHistory
                        )
                    }
                    composable(ROUTE_SCHEDULES) {
                        SchedulesScreen(
                            schedulesState = schedulesState,
                            onSaveSchedule = focusViewModel::saveSchedule,
                            onToggleSchedule = focusViewModel::toggleSchedule,
                            onDeleteSchedule = focusViewModel::deleteSchedule
                        )
                    }
                    composable(ROUTE_STUDIO) {
                        CoachStudioScreen(
                            selectedTier = selectedTier,
                            messages = chatMessages,
                            isChatStreaming = isChatStreaming,
                            chatError = chatError,
                            selectedVoice = selectedVoice,
                            ttsState = ttsState,
                            selectedResolution = selectedResolution,
                            imageState = imageState,
                            onSelectTier = aiViewModel::selectModelTier,
                            onSendChat = aiViewModel::sendChatMessage,
                            onSelectVoice = aiViewModel::selectVoice,
                            onSpeakText = aiViewModel::speakText,
                            onStopSpeech = aiViewModel::stopSpeech,
                            onSelectResolution = aiViewModel::selectResolution,
                            onGenerateBackdrop = aiViewModel::generateBackdrop
                        )
                    }
                    composable(ROUTE_SETTINGS) {
                        SettingsAndIntegrationScreen(
                            userEmail = userEmail,
                            monitoringStatus = monitoringStatus,
                            preferences = preferences,
                            selfTestResults = selfTestResults,
                            onRefreshStatus = focusViewModel::refreshDeviceTelemetry,
                            onOpenPermissionSettings = focusViewModel::openPermissionSettings,
                            onRunSelfTest = focusViewModel::runRuleEngineSelfTest,
                            onSavePreferences = focusViewModel::savePreferences,
                            onSignOut = {
                                signOutUser(
                                    credentialManager = credentialManager,
                                    scope = scope
                                )
                            }
                        )
                    }
                }
            }
        }
    }
}
