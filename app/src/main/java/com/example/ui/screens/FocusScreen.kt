package com.example.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.SessionType
import com.example.engine.AmbientPreset
import com.example.engine.AudioPlaybackController
import com.example.engine.TimerStatus
import com.example.ui.theme.*
import com.example.ui.viewmodel.AppTab
import com.example.ui.viewmodel.MainViewModel
import com.example.ui.viewmodel.SubScreen

/**
 * Primary Pomodoro Focus screen backed by the application-scoped [com.example.engine.FocusSessionController].
 *
 * Live UI behavior:
 * - Displays quick-action shortcuts (hiding Prayer when disabled), preset tabs (`25/5`, `50/10`),
 *   session intention, compact Focus Sound + Focus Shield pairing pills, circular timer ring with
 *   tabular digits, and today's focus summary. Adapts into a two-pane Focus dashboard on tablets
 *   ([SylhexWidthClass.EXPANDED]) and constrains line width on medium viewports.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FocusScreen(
    viewModel: MainViewModel,
    widthClass: SylhexWidthClass = SylhexWidthClass.COMPACT,
    modifier: Modifier = Modifier
) {
    val timerState by viewModel.timerState.collectAsState()
    val allSessions by viewModel.allSessions.collectAsState()
    val activeTasks by viewModel.activeTasks.collectAsState()
    val activeProjects by viewModel.activeProjects.collectAsState()
    val prayerModuleEnabled by viewModel.prayerModuleEnabled.collectAsState()
    val coupledSoundId by viewModel.coupledSoundId.collectAsState()
    val autoPlayCoupledSound by viewModel.autoPlayCoupledSound.collectAsState()
    val customTracks by viewModel.customTracks.collectAsState()
    val focusShieldEnabled by viewModel.focusShieldEnabled.collectAsState()

    var showCancelDialog by remember { mutableStateOf(false) }
    var showIntentionDialog by remember { mutableStateOf(false) }
    var showSoundCouplingSheet by remember { mutableStateOf(false) }
    var intentionInput by remember { mutableStateOf(timerState.intention) }

    val coupledLabel = remember(coupledSoundId, customTracks) {
        AudioPlaybackController.resolveCoupledLabel(coupledSoundId, customTracks)
    }

    // Today's summary stats derived from persisted Room focus_sessions
    val todayStartMs = remember {
        java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, 0)
            set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
    val todaySessions = remember(allSessions) {
        allSessions.filter { it.startTime >= todayStartMs && it.sessionType == SessionType.WORK }
    }
    val todayFocusMinutes = remember(todaySessions) {
        todaySessions.sumOf { it.elapsedDurationSec } / 60
    }
    val todayCompletedCount = remember(todaySessions) {
        todaySessions.count { it.isCompleted }
    }
    val todayInterruptedCount = remember(todaySessions) {
        todaySessions.count { it.isInterrupted }
    }

    val associatedTask = remember(timerState.taskId, activeTasks) {
        activeTasks.firstOrNull { it.id == timerState.taskId }
    }
    val associatedProject = remember(timerState.projectId, activeProjects) {
        activeProjects.firstOrNull { it.id == timerState.projectId }
    }

    // Extract reusable Focus controls & telemetry panes so Compact/Medium stack vertically
    // while Expanded tablet widths arrange planning controls alongside the hero timer ring.
    val planningPaneContent: @Composable () -> Unit = {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Quick Shortcuts Row (Prayer shortcut is hidden when optional Prayer module is disabled)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                ShortcutPill(
                    icon = Icons.Default.CheckCircle,
                    label = "To-do",
                    onClick = { viewModel.navigateToTab(AppTab.TASKS) }
                )
                ShortcutPill(
                    icon = Icons.Default.MedicalServices,
                    label = "Medicine",
                    onClick = { viewModel.pushSubScreen(SubScreen.MedicineManager) }
                )
                ShortcutPill(
                    icon = Icons.Default.SelfImprovement,
                    label = "Meditate",
                    onClick = { viewModel.pushSubScreen(SubScreen.MeditationTimer) }
                )
                if (prayerModuleEnabled) {
                    ShortcutPill(
                        icon = Icons.Default.AccessTime,
                        label = "Prayer",
                        onClick = { viewModel.pushSubScreen(SubScreen.PrayerTimes) }
                    )
                }
                ShortcutPill(
                    icon = Icons.Default.Headphones,
                    label = "Listening",
                    onClick = { viewModel.navigateToTab(AppTab.LISTENING) }
                )
            }

            // Preset Selector (Only active when IDLE)
            if (timerState.status == TimerStatus.IDLE) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(SurfaceCard, shape = RoundedCornerShape(12.dp))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    val is25 = timerState.workDurationMin == 25 && timerState.shortBreakMin == 5
                    val is50 = timerState.workDurationMin == 50 && timerState.shortBreakMin == 10

                    PresetTabItem(
                        label = "25/5 Standard",
                        selected = is25,
                        onClick = {
                            viewModel.focusSessionController.updateSettings(
                                workMin = 25,
                                shortBreakMin = 5,
                                longBreakMin = 15,
                                rounds = 4,
                                autoTransition = timerState.autoTransition,
                                sound = timerState.soundEnabled,
                                vibration = timerState.vibrationEnabled
                            )
                        }
                    )
                    PresetTabItem(
                        label = "50/10 Deep",
                        selected = is50,
                        onClick = {
                            viewModel.focusSessionController.updateSettings(
                                workMin = 50,
                                shortBreakMin = 10,
                                longBreakMin = 20,
                                rounds = 3,
                                autoTransition = timerState.autoTransition,
                                sound = timerState.soundEnabled,
                                vibration = timerState.vibrationEnabled
                            )
                        }
                    )
                }
            }

            // Intention Card
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable {
                        intentionInput = timerState.intention
                        showIntentionDialog = true
                    }
                    .testTag("card_intention"),
                colors = CardDefaults.cardColors(containerColor = SurfaceCard),
                shape = RoundedCornerShape(16.dp),
                border = CardDefaults.outlinedCardBorder().copy(brush = SolidColor(SurfaceBorder))
            ) {
                Row(
                    modifier = Modifier
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Flag,
                            contentDescription = null,
                            tint = AccentAmber,
                            modifier = Modifier.size(20.dp)
                        )
                        Column {
                            Text(
                                text = if (timerState.intention.isNotBlank()) timerState.intention else "Tap to set session intention...",
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = if (timerState.intention.isNotBlank()) FontWeight.SemiBold else FontWeight.Normal
                                ),
                                color = if (timerState.intention.isNotBlank()) TextPrimaryDark else TextMutedDark,
                                maxLines = 1
                            )
                            if (associatedTask != null) {
                                Text(
                                    text = "Task: ${associatedTask.title}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AccentBlue
                                )
                            } else if (associatedProject != null) {
                                Text(
                                    text = "Project: ${associatedProject.name}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AccentTeal
                                )
                            }
                        }
                    }
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = "Edit session intention",
                        tint = TextMutedDark,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            // Compact Focus Sound Coupling + Focus Shield Pills
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    color = SurfaceCard,
                    shape = RoundedCornerShape(12.dp),
                    border = CardDefaults.outlinedCardBorder().copy(
                        brush = SolidColor(if (autoPlayCoupledSound && coupledSoundId != null) AccentTeal else SurfaceBorder)
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { showSoundCouplingSheet = true }
                        .testTag("pill_focus_sound")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.MusicNote,
                            contentDescription = "Configure coupled Focus sound",
                            tint = if (autoPlayCoupledSound && coupledSoundId != null) AccentTeal else AccentBlue,
                            modifier = Modifier.size(16.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "FOCUS SOUND",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMutedDark
                            )
                            Text(
                                text = if (coupledSoundId == null) {
                                    "Tap to pair audio"
                                } else if (autoPlayCoupledSound) {
                                    "$coupledLabel • Auto"
                                } else {
                                    "$coupledLabel • Manual"
                                },
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = TextPrimaryDark,
                                maxLines = 1
                            )
                        }
                    }
                }

                Surface(
                    color = SurfaceCard,
                    shape = RoundedCornerShape(12.dp),
                    border = CardDefaults.outlinedCardBorder().copy(
                        brush = SolidColor(if (focusShieldEnabled) AccentAmber else SurfaceBorder)
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { viewModel.pushSubScreen(SubScreen.Settings) }
                        .testTag("pill_focus_shield")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.DoNotDisturbOn,
                            contentDescription = "Focus Shield DND Settings",
                            tint = if (focusShieldEnabled) AccentAmber else TextMutedDark,
                            modifier = Modifier.size(16.dp)
                        )
                        Column {
                            Text("SHIELD", style = MaterialTheme.typography.labelSmall, color = TextMutedDark)
                            Text(
                                text = if (focusShieldEnabled) "Auto DND" else "Off",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = if (focusShieldEnabled) AccentAmber else TextSecondaryDark
                            )
                        }
                    }
                }
            }
        }
    }

    val todaySummaryCard: @Composable () -> Unit = {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp)
                .testTag("card_today_summary"),
            colors = CardDefaults.cardColors(containerColor = SurfaceCard),
            shape = RoundedCornerShape(16.dp),
            border = CardDefaults.outlinedCardBorder().copy(brush = SolidColor(SurfaceBorder))
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "TODAY'S RHYTHM",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
                    color = AccentBlue
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceAround
                ) {
                    MetricColumn(
                        value = "${todayFocusMinutes}m",
                        label = "Focus Time",
                        color = AccentBlue
                    )
                    MetricColumn(
                        value = "$todayCompletedCount",
                        label = "Completed",
                        color = AccentGreen
                    )
                    MetricColumn(
                        value = "$todayInterruptedCount",
                        label = "Interrupted",
                        color = if (todayInterruptedCount > 0) AccentRose else TextMutedDark
                    )
                }
            }
        }
    }

    val timerRingAndControlsContent: @Composable () -> Unit = {
        val mins = timerState.remainingSec / 60
        val secs = timerState.remainingSec % 60
        val phaseTitle = when (timerState.sessionType) {
            SessionType.WORK -> "FOCUS SESSION"
            SessionType.SHORT_BREAK -> "SHORT BREAK"
            SessionType.LONG_BREAK -> "LONG RECOVERY"
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Merge TalkBack announcement so screen readers read phase, countdown, and round as one unit.
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(250.dp)
                    .padding(6.dp)
                    .semantics(mergeDescendants = true) {
                        contentDescription = "$phaseTitle, $mins minutes $secs seconds remaining, Round ${timerState.currentRound} of ${timerState.totalRoundsBeforeLongBreak}"
                    }
                    .testTag("pomodoro_circular_display")
            ) {
                val progress = remember(timerState.remainingSec, timerState.totalDurationSec) {
                    if (timerState.totalDurationSec > 0) {
                        (timerState.remainingSec.toFloat() / timerState.totalDurationSec.toFloat()).coerceIn(0f, 1f)
                    } else 0f
                }
                val animatedProgress by animateFloatAsState(targetValue = progress, label = "timer_progress")

                val activeColor = when (timerState.sessionType) {
                    SessionType.WORK -> AccentBlue
                    SessionType.SHORT_BREAK -> AccentTeal
                    SessionType.LONG_BREAK -> AccentAmber
                }

                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokeWidth = 14.dp.toPx()
                    drawCircle(
                        color = SurfaceCard,
                        style = Stroke(width = strokeWidth)
                    )
                    drawArc(
                        color = activeColor,
                        startAngle = -90f,
                        sweepAngle = 360f * animatedProgress,
                        useCenter = false,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                    )
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Surface(
                        color = activeColor.copy(alpha = 0.15f),
                        shape = RoundedCornerShape(20.dp),
                        border = CardDefaults.outlinedCardBorder().copy(brush = SolidColor(activeColor.copy(alpha = 0.4f)))
                    ) {
                        Text(
                            text = phaseTitle,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
                            color = activeColor,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Text(
                        text = String.format("%02d:%02d", mins, secs),
                        style = MaterialTheme.typography.displayMedium.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 2.sp,
                            fontFeatureSettings = "tnum"
                        ),
                        color = TextPrimaryDark
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = "Round ${timerState.currentRound} of ${timerState.totalRoundsBeforeLongBreak}",
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        color = TextMutedDark
                    )
                }
            }

            // Primary Timer Controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                when (timerState.status) {
                    TimerStatus.IDLE -> {
                        Button(
                            onClick = { viewModel.focusSessionController.startSession(intention = timerState.intention) },
                            modifier = Modifier
                                .height(56.dp)
                                .fillMaxWidth(0.75f)
                                .testTag("btn_timer_start"),
                            colors = ButtonDefaults.buttonColors(containerColor = AccentBlue),
                            shape = RoundedCornerShape(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = null,
                                tint = DeepNavyBackground,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Start Focus",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = DeepNavyBackground
                            )
                        }
                    }
                    TimerStatus.RUNNING -> {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = { showCancelDialog = true },
                                modifier = Modifier
                                    .size(50.dp)
                                    .clip(CircleShape)
                                    .background(SurfaceCard)
                                    .testTag("btn_timer_cancel")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Cancel Session",
                                    tint = AccentRose
                                )
                            }

                            Button(
                                onClick = { viewModel.focusSessionController.pauseSession() },
                                modifier = Modifier
                                    .height(56.dp)
                                    .width(150.dp)
                                    .testTag("btn_timer_pause"),
                                colors = ButtonDefaults.buttonColors(containerColor = AccentBlue),
                                shape = RoundedCornerShape(28.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Pause,
                                    contentDescription = null,
                                    tint = DeepNavyBackground
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Pause",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = DeepNavyBackground
                                )
                            }

                            IconButton(
                                onClick = { viewModel.focusSessionController.finishEarly() },
                                modifier = Modifier
                                    .size(50.dp)
                                    .clip(CircleShape)
                                    .background(SurfaceCard)
                                    .testTag("btn_timer_finish")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "Finish Early",
                                    tint = AccentGreen
                                )
                            }
                        }
                    }
                    TimerStatus.PAUSED -> {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = { showCancelDialog = true },
                                modifier = Modifier
                                    .size(50.dp)
                                    .clip(CircleShape)
                                    .background(SurfaceCard)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Cancel Session",
                                    tint = AccentRose
                                )
                            }

                            Button(
                                onClick = { viewModel.focusSessionController.resumeSession() },
                                modifier = Modifier
                                    .height(56.dp)
                                    .width(150.dp)
                                    .testTag("btn_timer_resume"),
                                colors = ButtonDefaults.buttonColors(containerColor = AccentBlue),
                                shape = RoundedCornerShape(28.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = null,
                                    tint = DeepNavyBackground
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Resume",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = DeepNavyBackground
                                )
                            }

                            IconButton(
                                onClick = { viewModel.focusSessionController.finishEarly() },
                                modifier = Modifier
                                    .size(50.dp)
                                    .clip(CircleShape)
                                    .background(SurfaceCard)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "Finish Early",
                                    tint = AccentGreen
                                )
                            }
                        }
                    }
                    TimerStatus.FINISHED -> {
                        Button(
                            onClick = { viewModel.focusSessionController.startSession() },
                            modifier = Modifier
                                .height(56.dp)
                                .fillMaxWidth(0.75f),
                            colors = ButtonDefaults.buttonColors(containerColor = AccentGreen),
                            shape = RoundedCornerShape(28.dp)
                        ) {
                            Text(
                                text = "Start Next Session",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = DeepNavyBackground
                            )
                        }
                    }
                }
            }

            if (timerState.sessionType != SessionType.WORK && timerState.status != TimerStatus.IDLE) {
                TextButton(
                    onClick = { viewModel.focusSessionController.skipBreak() },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("btn_skip_break")
                ) {
                    Text("Skip Break & Start Focus", color = AccentTeal)
                }
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(DeepNavyBackground),
        contentAlignment = Alignment.TopCenter
    ) {
        if (widthClass == SylhexWidthClass.EXPANDED) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    planningPaneContent()
                    todaySummaryCard()
                }
                Box(
                    modifier = Modifier.weight(1f).padding(top = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    timerRingAndControlsContent()
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp)
                    .widthIn(max = 600.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                planningPaneContent()
                timerRingAndControlsContent()
                todaySummaryCard()
            }
        }
    }

    if (showSoundCouplingSheet) {
        ModalBottomSheet(
            onDismissRequest = { showSoundCouplingSheet = false },
            containerColor = SurfaceNavy
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Pair Focus Ambient Sound",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = TextPrimaryDark
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Auto-play & gentle fade with Focus",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimaryDark
                        )
                        Text(
                            text = "Starts on Focus, fades & pauses on Break/Pause while keeping your volume level.",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMutedDark
                        )
                    }
                    Switch(
                        checked = autoPlayCoupledSound,
                        onCheckedChange = { enabled ->
                            viewModel.setCoupledSound(coupledSoundId, enabled)
                        },
                        modifier = Modifier.testTag("switch_auto_play_coupled")
                    )
                }

                HorizontalDivider(color = SurfaceBorder)

                CoupledSoundOptionRow(
                    label = "None (Silent Focus)",
                    selected = coupledSoundId == null,
                    onClick = { viewModel.setCoupledSound(null, false) }
                )

                Text(
                    text = "AMBIENT SOUNDSCAPES",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = AccentBlue
                )
                AmbientPreset.values().filter { it != AmbientPreset.NONE }.forEach { preset ->
                    val id = AudioPlaybackController.presetSoundId(preset)
                    CoupledSoundOptionRow(
                        label = "${preset.title} — ${preset.subtitle}",
                        selected = coupledSoundId == id,
                        onClick = { viewModel.setCoupledSound(id, true) }
                    )
                }

                if (customTracks.isNotEmpty()) {
                    Text(
                        text = "YOUR LOCAL TRACKS (${customTracks.size})",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = AccentTeal
                    )
                    customTracks.forEach { track ->
                        val id = AudioPlaybackController.trackSoundId(track.uri)
                        CoupledSoundOptionRow(
                            label = track.title,
                            selected = coupledSoundId == id,
                            onClick = { viewModel.setCoupledSound(id, true) }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }

    if (showCancelDialog) {
        AlertDialog(
            onDismissRequest = { showCancelDialog = false },
            title = { Text("Cancel Active Session?") },
            text = { Text("Your elapsed focus time will be logged as interrupted. Are you sure you want to cancel?") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.focusSessionController.cancelSession("Manual cancellation")
                        showCancelDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AccentRose)
                ) {
                    Text("Yes, Cancel", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCancelDialog = false }) {
                    Text("Keep Focusing")
                }
            },
            containerColor = SurfaceNavy
        )
    }

    if (showIntentionDialog) {
        AlertDialog(
            onDismissRequest = { showIntentionDialog = false },
            title = { Text("Session Intention") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Define what you intend to accomplish during this round:")
                    OutlinedTextField(
                        value = intentionInput,
                        onValueChange = { intentionInput = it },
                        placeholder = { Text("e.g. Write test suite, Refactor repository...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (timerState.status == TimerStatus.IDLE) {
                            viewModel.focusSessionController.startSession(
                                sessionType = timerState.sessionType,
                                durationSec = timerState.totalDurationSec,
                                intention = intentionInput,
                                taskId = timerState.taskId,
                                projectId = timerState.projectId
                            )
                        } else {
                            viewModel.focusSessionController.setIntentionOnly(intentionInput)
                        }
                        showIntentionDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AccentBlue)
                ) {
                    Text(if (timerState.status == TimerStatus.IDLE) "Start with Intention" else "Save Intention", color = DeepNavyBackground)
                }
            },
            dismissButton = {
                TextButton(onClick = { showIntentionDialog = false }) {
                    Text("Close")
                }
            },
            containerColor = SurfaceNavy
        )
    }
}

@Composable
private fun CoupledSoundOptionRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        color = if (selected) AccentBlue.copy(alpha = 0.16f) else SurfaceCard,
        shape = RoundedCornerShape(10.dp),
        border = CardDefaults.outlinedCardBorder().copy(
            brush = SolidColor(if (selected) AccentBlue else SurfaceBorder)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = if (selected) AccentBlue else TextPrimaryDark,
                modifier = Modifier.weight(1f)
            )
            if (selected) {
                Icon(Icons.Default.Check, contentDescription = "Selected", tint = AccentBlue, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun PresetTabItem(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) AccentBlue else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = if (selected) DeepNavyBackground else TextSecondaryDark
        )
    }
}

@Composable
private fun ShortcutPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .background(SurfaceCard, shape = CircleShape)
                .border(1.dp, SurfaceBorder, shape = CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = AccentBlue,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondaryDark
        )
    }
}

@Composable
private fun MetricColumn(
    value: String,
    label: String,
    color: Color
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge.copy(
                fontWeight = FontWeight.Bold,
                fontFeatureSettings = "tnum"
            ),
            color = color
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextMutedDark
        )
    }
}
