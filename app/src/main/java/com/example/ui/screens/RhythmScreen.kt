package com.example.ui.screens

import android.media.AudioManager
import android.media.ToneGenerator
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.*
import com.example.data.repository.PrayerFocusPolicy
import com.example.ui.theme.*
import com.example.ui.viewmodel.MainViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

enum class RhythmSection { HABITS, MEDITATION, PRAYER, MEDICATION }

/**
 * Rhythm tab combining Habits & Recovery (with full history preservation), Mindful Breathing,
 * Optional Prayer Times (Focus-first), and Medication Tracking.
 */
@Composable
fun RhythmScreen(
    viewModel: MainViewModel,
    initialSection: RhythmSection = RhythmSection.HABITS,
    modifier: Modifier = Modifier
) {
    var selectedSection by remember { mutableStateOf(initialSection) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(DeepNavyBackground)
    ) {
        ScrollableTabRow(
            selectedTabIndex = selectedSection.ordinal,
            containerColor = SurfaceNavy,
            contentColor = TextPrimaryDark,
            edgePadding = 16.dp,
            indicator = {},
            divider = {}
        ) {
            val sections = listOf(
                Pair(RhythmSection.HABITS, "Habits & Recovery"),
                Pair(RhythmSection.MEDITATION, "Meditation"),
                Pair(RhythmSection.PRAYER, "Prayer Times"),
                Pair(RhythmSection.MEDICATION, "Medication")
            )
            sections.forEach { (sec, title) ->
                val isSelected = selectedSection == sec
                Tab(
                    selected = isSelected,
                    onClick = { selectedSection = sec },
                    text = {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                            ),
                            color = if (isSelected) AccentBlue else TextSecondaryDark
                        )
                    },
                    modifier = Modifier.testTag("rhythm_tab_${sec.name.lowercase()}")
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 760.dp)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                when (selectedSection) {
                    RhythmSection.HABITS -> HabitsTabContent(viewModel)
                    RhythmSection.MEDITATION -> MeditationTabContent(viewModel)
                    RhythmSection.PRAYER -> PrayerTabContent(viewModel)
                    RhythmSection.MEDICATION -> MedicationTabContent(viewModel)
                }
            }
        }
    }
}

// ----------------------------------------------------
// 1. HABITS & RECOVERY TAB
// ----------------------------------------------------
@Composable
fun HabitsTabContent(viewModel: MainViewModel) {
    val habits by viewModel.allHabits.collectAsState()
    val allHabitLogs by viewModel.allHabitLogs.collectAsState()
    var showAddDialog by remember { mutableStateOf(false) }
    var habitToCheckIn by remember { mutableStateOf<Habit?>(null) }
    var habitToSlipReset by remember { mutableStateOf<Habit?>(null) }
    var habitForHistory by remember { mutableStateOf<Habit?>(null) }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "DAILY HABITS & RECOVERY",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
                color = AccentTeal
            )
            Button(
                onClick = { showAddDialog = true },
                colors = ButtonDefaults.buttonColors(containerColor = AccentTeal),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.testTag("btn_add_habit")
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp), tint = DeepNavyBackground)
                Spacer(modifier = Modifier.width(4.dp))
                Text("New Habit", style = MaterialTheme.typography.labelSmall, color = DeepNavyBackground)
            }
        }

        if (habits.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "No habits tracked yet.\nCreate a positive habit or recovery goal.",
                    color = TextMutedDark,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                items(habits, key = { it.id }) { habit ->
                    val logCount = allHabitLogs.count { it.habitId == habit.id }
                    HabitCardItem(
                        habit = habit,
                        totalLogsCount = logCount,
                        onCheckIn = { habitToCheckIn = habit },
                        onSlipReset = { habitToSlipReset = habit },
                        onViewHistory = { habitForHistory = habit },
                        onDelete = { viewModel.deleteHabit(habit) }
                    )
                }
            }
        }
    }

    if (showAddDialog) {
        AddHabitDialog(
            onDismiss = { showAddDialog = false },
            onConfirm = { title, type, notes, triggerNotes ->
                viewModel.createHabit(title, type, notes, triggerNotes)
                showAddDialog = false
            }
        )
    }

    habitToCheckIn?.let { habit ->
        HabitCheckInDialog(
            habit = habit,
            isSlipReset = false,
            onDismiss = { habitToCheckIn = null },
            onConfirm = { notes, craving ->
                viewModel.checkInHabit(habit, notes, craving, isCompleted = true)
                habitToCheckIn = null
            }
        )
    }

    habitToSlipReset?.let { habit ->
        HabitCheckInDialog(
            habit = habit,
            isSlipReset = true,
            onDismiss = { habitToSlipReset = null },
            onConfirm = { notes, craving ->
                viewModel.checkInHabit(habit, notes, craving, isCompleted = false)
                habitToSlipReset = null
            }
        )
    }

    habitForHistory?.let { habit ->
        val logs = allHabitLogs.filter { it.habitId == habit.id }
        HabitHistoryDialog(
            habit = habit,
            logs = logs,
            onDismiss = { habitForHistory = null }
        )
    }
}

@Composable
fun HabitCardItem(
    habit: Habit,
    totalLogsCount: Int,
    onCheckIn: () -> Unit,
    onSlipReset: () -> Unit,
    onViewHistory: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth().testTag("habit_card_${habit.id}"),
        colors = CardDefaults.cardColors(containerColor = SurfaceCard),
        shape = RoundedCornerShape(14.dp),
        border = CardDefaults.outlinedCardBorder().copy(brush = androidx.compose.ui.graphics.SolidColor(SurfaceBorder))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = if (habit.habitType == HabitType.BUILD) AccentBlue.copy(alpha = 0.2f) else AccentAmber.copy(alpha = 0.2f)
                        ) {
                            Text(
                                text = if (habit.habitType == HabitType.BUILD) "BUILD" else "RECOVERY",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = if (habit.habitType == HabitType.BUILD) AccentBlue else AccentAmber,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        Text(
                            text = habit.title,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = TextPrimaryDark
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Streak: ${habit.streakCount}d  •  Best: ${habit.bestStreak}d  •  Logs: $totalLogsCount",
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        color = TextSecondaryDark
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onCheckIn,
                        modifier = Modifier
                            .size(48.dp)
                            .background(AccentTeal, shape = CircleShape)
                            .testTag("btn_checkin_habit_${habit.id}")
                    ) {
                        Icon(Icons.Default.Check, contentDescription = "Check in ${habit.title}", tint = DeepNavyBackground)
                    }
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = "Delete ${habit.title}", tint = TextMutedDark, modifier = Modifier.size(18.dp))
                    }
                }
            }

            if (habit.triggerNotes.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Triggers / Notes: ${habit.triggerNotes}",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMutedDark
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onViewHistory,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("History ($totalLogsCount)", style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"), color = AccentBlue)
                }
                OutlinedButton(
                    onClick = onSlipReset,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("btn_slip_reset_${habit.id}")
                ) {
                    Text("Log Slip / Reset", style = MaterialTheme.typography.labelSmall, color = AccentAmber)
                }
            }
        }
    }
}

// ----------------------------------------------------
// 2. MEDITATION TAB
// ----------------------------------------------------
@Composable
fun MeditationTabContent(viewModel: MainViewModel) {
    var selectedMinutes by remember { mutableStateOf(5) }
    var isRunning by remember { mutableStateOf(false) }
    var remainingSeconds by remember { mutableStateOf(5 * 60) }
    var breathPhase by remember { mutableStateOf("Inhale") }
    var showReflectionDialog by remember { mutableStateOf(false) }

    val infiniteTransition = rememberInfiniteTransition(label = "breathing")
    val breathScale by infiniteTransition.animateFloat(
        initialValue = 0.8f,
        targetValue = 1.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(4000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "breath_scale"
    )

    LaunchedEffect(isRunning) {
        if (isRunning) {
            remainingSeconds = selectedMinutes * 60
            while (isActive && remainingSeconds > 0) {
                delay(1000L)
                remainingSeconds--
                val cycleSec = remainingSeconds % 16
                breathPhase = when {
                    cycleSec in 12..15 -> "Inhale"
                    cycleSec in 8..11 -> "Hold"
                    cycleSec in 4..7 -> "Exhale"
                    else -> "Rest"
                }
            }
            if (remainingSeconds <= 0) {
                isRunning = false
                try {
                    ToneGenerator(AudioManager.STREAM_NOTIFICATION, 80).startTone(ToneGenerator.TONE_PROP_BEEP, 700)
                } catch (_: Exception) {}
                showReflectionDialog = true
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "MINDFUL BREATHING & MEDITATION",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
            color = AccentBlue
        )

        if (!isRunning) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(3, 5, 10, 15, 20).forEach { mins ->
                    val isSel = selectedMinutes == mins
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isSel) AccentBlue else SurfaceCard)
                            .clickable { selectedMinutes = mins }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${mins}m",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = "tnum"
                            ),
                            color = if (isSel) DeepNavyBackground else TextSecondaryDark
                        )
                    }
                }
            }
        }

        Box(
            modifier = Modifier.size(220.dp),
            contentAlignment = Alignment.Center
        ) {
            val scale = if (isRunning) breathScale else 1f
            Canvas(modifier = Modifier.size(180.dp * scale)) {
                drawCircle(color = AccentBlue.copy(alpha = 0.2f))
                drawCircle(color = AccentTeal.copy(alpha = 0.4f), radius = size.minDimension / 2.6f)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = if (isRunning) breathPhase else "Ready",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = TextPrimaryDark
                )
                if (isRunning) {
                    val m = remainingSeconds / 60
                    val s = remainingSeconds % 60
                    Text(
                        text = String.format("%02d:%02d", m, s),
                        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                        color = AccentBlue
                    )
                }
            }
        }

        Button(
            onClick = {
                if (isRunning) {
                    isRunning = false
                } else {
                    remainingSeconds = selectedMinutes * 60
                    isRunning = true
                }
            },
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isRunning) AccentRose else AccentBlue
            ),
            modifier = Modifier
                .height(50.dp)
                .fillMaxWidth(0.6f)
                .testTag("btn_meditation_toggle"),
            shape = RoundedCornerShape(25.dp)
        ) {
            Text(
                text = if (isRunning) "End Session" else "Begin Meditation",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = if (isRunning) Color.White else DeepNavyBackground
            )
        }
    }

    if (showReflectionDialog) {
        var reflectionText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showReflectionDialog = false },
            title = { Text("Post-Meditation Reflection") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("How did this session feel? Record your thoughts or observations:")
                    OutlinedTextField(
                        value = reflectionText,
                        onValueChange = { reflectionText = it },
                        placeholder = { Text("Calm, focused, body relaxed...") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.logMeditation(selectedMinutes, reflectionText)
                        showReflectionDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AccentBlue)
                ) {
                    Text("Save Log", color = DeepNavyBackground)
                }
            },
            dismissButton = {
                TextButton(onClick = { showReflectionDialog = false }) { Text("Skip") }
            },
            containerColor = SurfaceNavy
        )
    }
}

// ----------------------------------------------------
// 3. OPTIONAL PRAYER TIMES TAB (FOCUS-FIRST PRIORITY)
// ----------------------------------------------------
@Composable
fun PrayerTabContent(viewModel: MainViewModel) {
    val prayerEnabled by viewModel.prayerModuleEnabled.collectAsState()
    val prayerPolicy by viewModel.prayerFocusPolicy.collectAsState()
    val schedule by viewModel.currentPrayerSchedule.collectAsState()
    val selectedCity by viewModel.selectedCity.collectAsState()
    val currentMethod by viewModel.prayerMethod.collectAsState()
    val currentAsr by viewModel.asrMethod.collectAsState()

    var showLocationPicker by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Optional Module Toggle Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = SurfaceCard),
            shape = RoundedCornerShape(14.dp),
            border = CardDefaults.outlinedCardBorder().copy(brush = androidx.compose.ui.graphics.SolidColor(SurfaceBorder))
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Optional Prayer Module",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = TextPrimaryDark
                    )
                    Text(
                        text = if (prayerEnabled) {
                            "Policy: ${if (prayerPolicy == PrayerFocusPolicy.NOTIFY_ONLY) "Notify Only (Focus stays active)" else "Pause Focus on alert"}"
                        } else {
                            "Disabled. Home shortcut is hidden and prayer alarms are off."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMutedDark
                    )
                }
                Switch(
                    checked = prayerEnabled,
                    onCheckedChange = { viewModel.setPrayerModuleEnabled(it) },
                    modifier = Modifier.testTag("switch_rhythm_prayer")
                )
            }
        }

        if (!prayerEnabled) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = SurfaceNavy),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(
                    text = "Prayer Times is completely optional. Enable the switch above whenever you want offline astronomical prayer calculations and non-intrusive reminders.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondaryDark,
                    modifier = Modifier.padding(16.dp)
                )
            }
            return
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { showLocationPicker = true }
                    .padding(vertical = 4.dp, horizontal = 8.dp)
            ) {
                Icon(Icons.Default.LocationOn, contentDescription = null, tint = AccentAmber, modifier = Modifier.size(18.dp))
                Text(
                    text = selectedCity,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = TextPrimaryDark
                )
                Icon(Icons.Default.ArrowDropDown, contentDescription = null, tint = TextMutedDark)
            }
            Text(
                text = "100% Offline Math",
                style = MaterialTheme.typography.labelSmall,
                color = TextMutedDark
            )
        }

        Card(
            modifier = Modifier.fillMaxWidth().testTag("card_next_prayer"),
            colors = CardDefaults.cardColors(containerColor = SurfaceCard),
            shape = RoundedCornerShape(16.dp),
            border = CardDefaults.outlinedCardBorder().copy(brush = androidx.compose.ui.graphics.SolidColor(SurfaceBorder))
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "NEXT PRAYER",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
                    color = AccentAmber
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Column {
                        Text(
                            text = schedule.nextPrayerName,
                            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                            color = TextPrimaryDark
                        )
                        Text(
                            text = "in ${schedule.minutesUntilNext / 60}h ${schedule.minutesUntilNext % 60}m",
                            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                            color = AccentAmber
                        )
                    }
                    Text(
                        text = schedule.nextPrayerTime,
                        style = MaterialTheme.typography.headlineLarge.copy(
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum"
                        ),
                        color = AccentBlue
                    )
                }
            }
        }

        val prayers = listOf(
            Pair("Fajr", schedule.fajr),
            Pair("Sunrise", schedule.sunrise),
            Pair("Dhuhr", schedule.dhuhr),
            Pair("Asr", schedule.asr),
            Pair("Maghrib", schedule.maghrib),
            Pair("Isha", schedule.isha)
        )

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = SurfaceCard),
            shape = RoundedCornerShape(14.dp),
            border = CardDefaults.outlinedCardBorder().copy(brush = androidx.compose.ui.graphics.SolidColor(SurfaceBorder))
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                prayers.forEach { (name, time) ->
                    val isNext = schedule.nextPrayerName == name
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isNext) AccentBlue.copy(alpha = 0.1f) else Color.Transparent)
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = name,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = if (isNext) FontWeight.Bold else FontWeight.Normal
                            ),
                            color = if (isNext) AccentBlue else TextPrimaryDark
                        )
                        Text(
                            text = time,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = if (isNext) FontWeight.Bold else FontWeight.Normal,
                                fontFeatureSettings = "tnum"
                            ),
                            color = if (isNext) AccentBlue else TextSecondaryDark
                        )
                    }
                }
            }
        }
    }

    if (showLocationPicker) {
        LocationPickerDialog(
            currentCity = selectedCity,
            onDismiss = { showLocationPicker = false },
            onSelect = { city ->
                viewModel.updatePrayerSettings(city, currentMethod, currentAsr)
                showLocationPicker = false
            }
        )
    }
}
