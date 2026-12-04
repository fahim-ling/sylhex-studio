package com.example

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.service.AlarmScheduler
import com.example.service.NotificationHelper
import com.example.ui.components.BottomNavBar
import com.example.ui.components.HeaderBar
import com.example.ui.components.SideNavRail
import com.example.ui.screens.*
import com.example.ui.theme.*
import com.example.ui.viewmodel.AppTab
import com.example.ui.viewmodel.MainViewModel
import com.example.ui.viewmodel.SubScreen

/**
 * Single-activity Compose entry point for SYLHEX Focus.
 * Reads all state from [MainViewModel] and the application-scoped controllers, and surfaces
 * non-blocking permission rationale banners with graceful fallbacks when notifications or exact alarms are denied.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SylhexFocusTheme {
                MainAppScreen()
            }
        }
    }
}

@Composable
fun MainAppScreen(viewModel: MainViewModel = viewModel()) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var notificationsGranted by remember {
        mutableStateOf(NotificationHelper.canPostNotifications(context))
    }
    var exactAlarmsGranted by remember {
        mutableStateOf(AlarmScheduler.canScheduleExactAlarms(context))
    }
    var notifBannerDismissed by remember { mutableStateOf(false) }
    var alarmBannerDismissed by remember { mutableStateOf(false) }

    val activeMedicines by viewModel.activeMedicines.collectAsState()
    val prayerEnabled by viewModel.prayerModuleEnabled.collectAsState()

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        notificationsGranted = granted || NotificationHelper.canPostNotifications(context)
    }

    // Re-check system permission state whenever the user returns from system Settings.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notificationsGranted = NotificationHelper.canPostNotifications(context)
                exactAlarmsGranted = AlarmScheduler.canScheduleExactAlarms(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notificationsGranted) {
            runCatching { permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
        }
    }

    val currentTab by viewModel.currentTab.collectAsState()
    val activeSubScreen by viewModel.activeSubScreen.collectAsState()
    var showAiCoachDialog by remember { mutableStateOf(false) }

    // Ensure hardware Back button returns from secondary screens to the active tab.
    BackHandler(enabled = activeSubScreen !is SubScreen.None) {
        viewModel.popSubScreen()
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val widthClass = SylhexWidthClass.fromWidth(maxWidth)
        val useNavRail = widthClass == SylhexWidthClass.EXPANDED

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = {
                if (activeSubScreen is SubScreen.None) {
                    HeaderBar(
                        onSettingsClick = { viewModel.pushSubScreen(SubScreen.Settings) },
                        onAiCoachClick = { showAiCoachDialog = true }
                    )
                }
            },
            bottomBar = {
                if (activeSubScreen is SubScreen.None && !useNavRail) {
                    BottomNavBar(
                        selectedTab = currentTab,
                        onTabSelected = { tab -> viewModel.navigateToTab(tab) }
                    )
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (activeSubScreen is SubScreen.None && useNavRail) {
                    SideNavRail(
                        selectedTab = currentTab,
                        onTabSelected = { tab -> viewModel.navigateToTab(tab) }
                    )
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
            // Non-blocking rationale banner if notifications are denied (timer/medicine alerts fall back to in-app UI)
            if (activeSubScreen is SubScreen.None && !notificationsGranted && !notifBannerDismissed) {
                PermissionRationaleBanner(
                    icon = Icons.Default.NotificationsOff,
                    title = "Notifications disabled",
                    message = "Timer progress, medication doses, and optional prayer alerts work inside the app, but lock-screen alerts require notification permission.",
                    actionLabel = "Enable",
                    onAction = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                            }
                            runCatching { context.startActivity(intent) }
                        } else {
                            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                    onDismiss = { notifBannerDismissed = true },
                    modifier = Modifier.testTag("banner_notifications_denied")
                )
            }

            // Non-blocking rationale banner if exact alarms are denied while reminders are configured
            val hasScheduledReminders = activeMedicines.any { it.notifyEnabled } || prayerEnabled
            if (activeSubScreen is SubScreen.None && !exactAlarmsGranted && hasScheduledReminders && !alarmBannerDismissed) {
                PermissionRationaleBanner(
                    icon = Icons.Default.Alarm,
                    title = "Exact alarms restricted",
                    message = "Using battery-friendly inexact reminders as fallback. Grant exact alarm access for minute-accurate medication & prayer alerts.",
                    actionLabel = "Allow",
                    onAction = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                                data = Uri.parse("package:${context.packageName}")
                            }
                            runCatching { context.startActivity(intent) }
                        }
                    },
                    onDismiss = { alarmBannerDismissed = true },
                    modifier = Modifier.testTag("banner_exact_alarm_denied")
                )
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (val sub = activeSubScreen) {
                    is SubScreen.ProjectDetail -> {
                        ProjectDetailScreen(
                            projectId = sub.projectId,
                            viewModel = viewModel
                        )
                    }
                    is SubScreen.Settings -> {
                        SettingsScreen(viewModel = viewModel)
                    }
                    is SubScreen.MedicineManager -> {
                        RhythmScreen(
                            viewModel = viewModel,
                            initialSection = RhythmSection.MEDICATION
                        )
                    }
                    is SubScreen.MeditationTimer -> {
                        RhythmScreen(
                            viewModel = viewModel,
                            initialSection = RhythmSection.MEDITATION
                        )
                    }
                    is SubScreen.PrayerTimes -> {
                        RhythmScreen(
                            viewModel = viewModel,
                            initialSection = RhythmSection.PRAYER
                        )
                    }
                    is SubScreen.HabitTracker -> {
                        RhythmScreen(
                            viewModel = viewModel,
                            initialSection = RhythmSection.HABITS
                        )
                    }
                    is SubScreen.EncryptedBackup -> {
                        SettingsScreen(viewModel = viewModel)
                    }
                    is SubScreen.AiCoach -> {
                        showAiCoachDialog = true
                        viewModel.popSubScreen()
                    }
                    SubScreen.None -> {
                        when (currentTab) {
                            AppTab.FOCUS -> FocusScreen(viewModel = viewModel, widthClass = widthClass)
                            AppTab.TASKS -> TasksScreen(viewModel = viewModel, widthClass = widthClass)
                            AppTab.RHYTHM -> RhythmScreen(viewModel = viewModel)
                            AppTab.LISTENING -> ListeningScreen(viewModel = viewModel)
                            AppTab.INSIGHTS -> InsightsScreen(viewModel = viewModel, widthClass = widthClass)
                        }
                    }
                }
            }
        }
            }
        }

    if (showAiCoachDialog) {
        AiCoachDialog(
            viewModel = viewModel,
            onDismiss = { showAiCoachDialog = false }
        )
    }
    }
}

@Composable
private fun PermissionRationaleBanner(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    message: String,
    actionLabel: String,
    onAction: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = SurfaceCard,
        shape = RoundedCornerShape(12.dp),
        border = CardDefaults.outlinedCardBorder().copy(brush = androidx.compose.ui.graphics.SolidColor(AccentAmber.copy(alpha = 0.5f))),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(icon, contentDescription = null, tint = AccentAmber, modifier = Modifier.size(20.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = AccentAmber
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondaryDark
                )
            }
            TextButton(onClick = onAction, contentPadding = PaddingValues(horizontal = 8.dp)) {
                Text(actionLabel, color = AccentBlue, fontWeight = FontWeight.Bold)
            }
            IconButton(onClick = onDismiss) {
                Icon(Icons.Default.Close, contentDescription = "Dismiss banner", tint = TextMutedDark, modifier = Modifier.size(18.dp))
            }
        }
    }
}
