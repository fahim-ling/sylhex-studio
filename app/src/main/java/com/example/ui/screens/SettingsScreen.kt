package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.repository.PrayerFocusPolicy
import com.example.engine.AsrMethod
import com.example.engine.BackupPreview
import com.example.engine.CalculationMethod
import com.example.ui.theme.*
import com.example.ui.viewmodel.MainViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Settings & Privacy screen managing Pomodoro durations, Deep-Work threshold,
 * Optional Focus Shield (Auto DND with safe filter save/restore), Optional Prayer module
 * with Focus-First priority, and PBKDF2 + AES-256-GCM Encrypted Backup v2 (with v1 restore compat).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: MainViewModel,
    modifier: Modifier = Modifier
) {
    BackHandler {
        viewModel.popSubScreen()
    }

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()
    val timerState by viewModel.timerState.collectAsState()
    val prayerEnabled by viewModel.prayerModuleEnabled.collectAsState()
    val prayerFocusPolicy by viewModel.prayerFocusPolicy.collectAsState()
    val deepWorkThreshold by viewModel.deepWorkThresholdMinutes.collectAsState()
    val focusShieldEnabled by viewModel.focusShieldEnabled.collectAsState()
    val prayerMethod by viewModel.prayerMethod.collectAsState()
    val asrMethod by viewModel.asrMethod.collectAsState()
    val selectedCity by viewModel.selectedCity.collectAsState()

    var dndAccessGranted by remember {
        mutableStateOf(viewModel.focusShieldManager.isPolicyAccessGranted())
    }

    // Refresh Notification Policy access state whenever user returns from system Settings
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                dndAccessGranted = viewModel.focusShieldManager.isPolicyAccessGranted()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var workMin by remember(timerState.workDurationMin) { mutableStateOf(timerState.workDurationMin) }
    var shortBreakMin by remember(timerState.shortBreakMin) { mutableStateOf(timerState.shortBreakMin) }
    var longBreakMin by remember(timerState.longBreakMin) { mutableStateOf(timerState.longBreakMin) }
    var rounds by remember(timerState.totalRoundsBeforeLongBreak) { mutableStateOf(timerState.totalRoundsBeforeLongBreak) }
    var autoTransition by remember(timerState.autoTransition) { mutableStateOf(timerState.autoTransition) }
    var soundEnabled by remember(timerState.soundEnabled) { mutableStateOf(timerState.soundEnabled) }
    var vibEnabled by remember(timerState.vibrationEnabled) { mutableStateOf(timerState.vibrationEnabled) }

    var showExportDialog by remember { mutableStateOf(false) }
    var showRestoreDialog by remember { mutableStateOf(false) }
    var restorePreview by remember { mutableStateOf<BackupPreview?>(null) }
    var exportedCiphertext by remember { mutableStateOf<String?>(null) }
    var loadedBackupFileText by remember { mutableStateOf("") }

    val saveBackupFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val payload = exportedCiphertext ?: return@rememberLauncherForActivityResult
        if (uri != null) {
            coroutineScope.launch {
                val ok = runCatching {
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(payload.toByteArray(Charsets.UTF_8))
                        } ?: error("Unable to open output stream")
                    }
                }.isSuccess
                Toast.makeText(
                    context,
                    if (ok) "Encrypted backup v2 saved to file" else "Failed to write backup file",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    val openBackupFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            coroutineScope.launch {
                val text = runCatching {
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            BufferedReader(InputStreamReader(input, Charsets.UTF_8)).readText()
                        } ?: ""
                    }
                }.getOrDefault("")
                if (text.isNotBlank()) {
                    loadedBackupFileText = text
                    Toast.makeText(context, "Loaded backup file — enter password to verify", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "Selected file is empty or unreadable", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings & Privacy") },
                navigationIcon = {
                    IconButton(onClick = { viewModel.popSubScreen() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = SurfaceNavy,
                    titleContentColor = TextPrimaryDark,
                    navigationIconContentColor = TextPrimaryDark
                )
            )
        },
        containerColor = DeepNavyBackground
    ) { padding ->
        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.TopCenter
        ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Pomodoro Timer Durations & Deep Work Threshold
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = SurfaceCard),
                shape = RoundedCornerShape(14.dp),
                border = CardDefaults.outlinedCardBorder().copy(brush = SolidColor(SurfaceBorder))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "POMODORO DURATIONS & DEEP WORK",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
                        color = AccentBlue
                    )

                    DurationSelector(
                        label = "Focus Duration",
                        currentValue = workMin,
                        options = listOf(15, 20, 25, 30, 45, 50, 60),
                        onSelect = {
                            workMin = it
                            viewModel.focusSessionController.updateSettings(workMin, shortBreakMin, longBreakMin, rounds, autoTransition, soundEnabled, vibEnabled)
                        }
                    )

                    DurationSelector(
                        label = "Short Break",
                        currentValue = shortBreakMin,
                        options = listOf(3, 5, 8, 10),
                        onSelect = {
                            shortBreakMin = it
                            viewModel.focusSessionController.updateSettings(workMin, shortBreakMin, longBreakMin, rounds, autoTransition, soundEnabled, vibEnabled)
                        }
                    )

                    DurationSelector(
                        label = "Long Break",
                        currentValue = longBreakMin,
                        options = listOf(10, 15, 20, 30),
                        onSelect = {
                            longBreakMin = it
                            viewModel.focusSessionController.updateSettings(workMin, shortBreakMin, longBreakMin, rounds, autoTransition, soundEnabled, vibEnabled)
                        }
                    )

                    DurationSelector(
                        label = "Rounds before Long Break",
                        currentValue = rounds,
                        options = listOf(2, 3, 4, 5, 6),
                        onSelect = {
                            rounds = it
                            viewModel.focusSessionController.updateSettings(workMin, shortBreakMin, longBreakMin, rounds, autoTransition, soundEnabled, vibEnabled)
                        }
                    )

                    DurationSelector(
                        label = "Deep-Work Threshold (Analytics)",
                        currentValue = deepWorkThreshold,
                        options = listOf(20, 25, 35, 45, 50),
                        onSelect = { viewModel.setDeepWorkThresholdMinutes(it) }
                    )

                    HorizontalDivider(color = SurfaceBorder)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Auto-transition sessions", style = MaterialTheme.typography.bodyMedium, color = TextPrimaryDark)
                        Switch(
                            checked = autoTransition,
                            onCheckedChange = {
                                autoTransition = it
                                viewModel.focusSessionController.updateSettings(workMin, shortBreakMin, longBreakMin, rounds, autoTransition, soundEnabled, vibEnabled)
                            }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Completion Sound Alert", style = MaterialTheme.typography.bodyMedium, color = TextPrimaryDark)
                        Switch(
                            checked = soundEnabled,
                            onCheckedChange = {
                                soundEnabled = it
                                viewModel.focusSessionController.updateSettings(workMin, shortBreakMin, longBreakMin, rounds, autoTransition, soundEnabled, vibEnabled)
                            }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Completion Vibration", style = MaterialTheme.typography.bodyMedium, color = TextPrimaryDark)
                        Switch(
                            checked = vibEnabled,
                            onCheckedChange = {
                                vibEnabled = it
                                viewModel.focusSessionController.updateSettings(workMin, shortBreakMin, longBreakMin, rounds, autoTransition, soundEnabled, vibEnabled)
                            }
                        )
                    }
                }
            }

            // Optional Focus Shield (Auto Do-Not-Disturb)
            Card(
                modifier = Modifier.fillMaxWidth().testTag("card_focus_shield_settings"),
                colors = CardDefaults.cardColors(containerColor = SurfaceCard),
                shape = RoundedCornerShape(14.dp),
                border = CardDefaults.outlinedCardBorder().copy(brush = SolidColor(SurfaceBorder))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Default.DoNotDisturbOn, contentDescription = null, tint = AccentAmber, modifier = Modifier.size(18.dp))
                                Text(
                                    text = "FOCUS SHIELD (AUTO DND)",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
                                    color = AccentAmber
                                )
                            }
                            Text(
                                text = "Silences interruptions during active Focus rounds and restores your previous Do-Not-Disturb mode on Pause, Break, or Finish.",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMutedDark
                            )
                        }
                        Switch(
                            checked = focusShieldEnabled,
                            onCheckedChange = { enabled ->
                                viewModel.setFocusShieldEnabled(enabled)
                            },
                            modifier = Modifier.testTag("switch_focus_shield")
                        )
                    }

                    if (focusShieldEnabled && !dndAccessGranted) {
                        Surface(
                            color = DeepNavyBackground,
                            shape = RoundedCornerShape(10.dp),
                            border = CardDefaults.outlinedCardBorder().copy(brush = SolidColor(AccentAmber.copy(alpha = 0.5f)))
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp).fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "DND policy access required so Focus Shield can toggle Priority mode safely.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AccentAmber,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Button(
                                    onClick = {
                                        runCatching {
                                            context.startActivity(viewModel.focusShieldManager.buildPolicyAccessIntent())
                                        }.onFailure {
                                            Toast.makeText(context, "Unable to open DND settings on this device", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = AccentAmber),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    modifier = Modifier.testTag("btn_grant_dnd_access")
                                ) {
                                    Text("Grant Access", style = MaterialTheme.typography.labelSmall, color = DeepNavyBackground)
                                }
                            }
                        }
                    } else if (focusShieldEnabled && dndAccessGranted) {
                        Text(
                            text = "DND policy access granted • Ready for automatic shielding.",
                            style = MaterialTheme.typography.labelSmall,
                            color = AccentGreen
                        )
                    }
                }
            }

            // Optional Prayer Module & Focus-First Policy
            Card(
                modifier = Modifier.fillMaxWidth().testTag("card_prayer_settings"),
                colors = CardDefaults.cardColors(containerColor = SurfaceCard),
                shape = RoundedCornerShape(14.dp),
                border = CardDefaults.outlinedCardBorder().copy(brush = SolidColor(SurfaceBorder))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "OPTIONAL PRAYER MODULE",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
                                color = AccentAmber
                            )
                            Text(
                                text = "When disabled, hides Home shortcut and cancels prayer alarms.",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMutedDark
                            )
                        }
                        Switch(
                            checked = prayerEnabled,
                            onCheckedChange = { viewModel.setPrayerModuleEnabled(it) },
                            modifier = Modifier.testTag("switch_prayer_module")
                        )
                    }

                    if (prayerEnabled) {
                        HorizontalDivider(color = SurfaceBorder)
                        Text(
                            text = "During Active Focus Session:",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondaryDark
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = prayerFocusPolicy == PrayerFocusPolicy.NOTIFY_ONLY,
                                onClick = { viewModel.setPrayerFocusPolicy(PrayerFocusPolicy.NOTIFY_ONLY) },
                                label = { Text("Notify Only (Default)") },
                                modifier = Modifier.testTag("chip_policy_notify_only")
                            )
                            FilterChip(
                                selected = prayerFocusPolicy == PrayerFocusPolicy.PAUSE_FOCUS,
                                onClick = { viewModel.setPrayerFocusPolicy(PrayerFocusPolicy.PAUSE_FOCUS) },
                                label = { Text("Pause Focus") },
                                modifier = Modifier.testTag("chip_policy_pause_focus")
                            )
                        }

                        HorizontalDivider(color = SurfaceBorder)

                        Text("Calculation Method:", style = MaterialTheme.typography.labelSmall, color = TextMutedDark)
                        CalculationMethod.values().forEach { method ->
                            val isSel = prayerMethod == method
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { viewModel.updatePrayerSettings(selectedCity, method, asrMethod) }
                                    .padding(vertical = 6.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(method.title, color = if (isSel) AccentAmber else TextPrimaryDark, style = MaterialTheme.typography.bodySmall)
                                if (isSel) Icon(Icons.Default.Check, contentDescription = null, tint = AccentAmber, modifier = Modifier.size(16.dp))
                            }
                        }

                        HorizontalDivider(color = SurfaceBorder)

                        Text("Asr Calculation Shadow:", style = MaterialTheme.typography.labelSmall, color = TextMutedDark)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AsrMethod.values().forEach { asr ->
                                val isSel = asrMethod == asr
                                FilterChip(
                                    selected = isSel,
                                    onClick = { viewModel.updatePrayerSettings(selectedCity, prayerMethod, asr) },
                                    label = { Text(if (asr == AsrMethod.STANDARD) "Standard (1x)" else "Hanafi (2x)") }
                                )
                            }
                        }
                    }
                }
            }

            // Encrypted Backup & Restore v2 Card
            Card(
                modifier = Modifier.fillMaxWidth().testTag("card_backup_restore"),
                colors = CardDefaults.cardColors(containerColor = SurfaceCard),
                shape = RoundedCornerShape(14.dp),
                border = CardDefaults.outlinedCardBorder().copy(brush = SolidColor(SurfaceBorder))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Default.Lock, contentDescription = null, tint = AccentTeal, modifier = Modifier.size(18.dp))
                        Text(
                            text = "ENCRYPTED BACKUP v2 & RESTORE",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
                            color = AccentTeal
                        )
                    }
                    Text(
                        text = "PBKDF2-HMAC-SHA256 + AES-256-GCM authenticated encryption covering all v2 tables (including bookmarks, recurrence, session analytics & logs) with backward-compatible v1 restore.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondaryDark
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { showExportDialog = true },
                            colors = ButtonDefaults.buttonColors(containerColor = AccentTeal),
                            modifier = Modifier.weight(1f).testTag("btn_export_backup")
                        ) {
                            Text("Export Backup", color = DeepNavyBackground, style = MaterialTheme.typography.labelSmall)
                        }

                        OutlinedButton(
                            onClick = {
                                loadedBackupFileText = ""
                                restorePreview = null
                                showRestoreDialog = true
                            },
                            modifier = Modifier.weight(1f).testTag("btn_restore_backup")
                        ) {
                            Text("Restore Backup", color = AccentTeal, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }

            // Privacy & Architecture Guarantee
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = SurfaceNavy),
                shape = RoundedCornerShape(14.dp),
                border = CardDefaults.outlinedCardBorder().copy(brush = SolidColor(SurfaceBorder))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("SYLHEX PRIVACY MANIFESTO", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp), color = TextMutedDark)
                    Text(
                        text = "• 100% Local-first: all databases reside on your device.\n" +
                               "• Zero network calls, zero third-party trackers, zero telemetry.\n" +
                               "• Medication, habit & prayer logs never leave your device.\n" +
                               "• Pure offline astronomical prayer equations (zero GPS required).",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondaryDark,
                        lineHeight = 20.sp
                    )
                }
            }
        }
        }
    }

    if (showExportDialog) {
        var password by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = {
                showExportDialog = false
                exportedCiphertext = null
            },
            title = { Text("Export Encrypted Backup v2") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Enter a master password to encrypt your entire local database (PBKDF2 + AES-256-GCM):")
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("Encryption Password (min 4 chars)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("input_export_password")
                    )
                    Text("Warning: If you lose this password, your backup cannot be decrypted.", style = MaterialTheme.typography.labelSmall, color = AccentRose)

                    if (exportedCiphertext != null) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text("Encrypted v2 Payload Ready!", color = AccentGreen, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                                    saveBackupFileLauncher.launch("sylhex_backup_$stamp.json")
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = AccentTeal),
                                modifier = Modifier.weight(1f).testTag("btn_save_backup_file")
                            ) {
                                Text("Save File", color = DeepNavyBackground, style = MaterialTheme.typography.labelSmall)
                            }
                            OutlinedButton(
                                onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("SYLHEX_BACKUP", exportedCiphertext))
                                    Toast.makeText(context, "Encrypted backup copied to clipboard", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Copy JSON", color = AccentBlue, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                if (exportedCiphertext == null) {
                    Button(
                        onClick = {
                            if (password.length >= 4) {
                                coroutineScope.launch {
                                    try {
                                        exportedCiphertext = viewModel.exportEncryptedBackup(password)
                                    } catch (e: Exception) {
                                        Toast.makeText(context, "Export error: ${e.message}", Toast.LENGTH_LONG).show()
                                    }
                                }
                            } else {
                                Toast.makeText(context, "Password must be at least 4 chars", Toast.LENGTH_SHORT).show()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AccentTeal),
                        modifier = Modifier.testTag("btn_confirm_export")
                    ) {
                        Text("Encrypt Backup", color = DeepNavyBackground)
                    }
                } else {
                    Button(onClick = {
                        showExportDialog = false
                        exportedCiphertext = null
                    }) { Text("Done") }
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showExportDialog = false
                    exportedCiphertext = null
                }) { Text("Close") }
            },
            containerColor = SurfaceNavy
        )
    }

    if (showRestoreDialog) {
        var password by remember { mutableStateOf("") }
        var backupText by remember(loadedBackupFileText) { mutableStateOf(loadedBackupFileText) }
        var errorMessage by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = {
                showRestoreDialog = false
                restorePreview = null
            },
            title = { Text(if (restorePreview == null) "Restore Encrypted Backup" else "Confirm Atomic Restore") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (restorePreview == null) {
                        Text("Load an encrypted v1/v2 backup file or paste its JSON envelope:")
                        OutlinedButton(
                            onClick = { openBackupFileLauncher.launch(arrayOf("application/json", "text/plain")) },
                            modifier = Modifier.fillMaxWidth().testTag("btn_load_backup_file")
                        ) {
                            Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Choose Backup File")
                        }
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text("Backup Password") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("input_restore_password")
                        )
                        OutlinedTextField(
                            value = backupText,
                            onValueChange = { backupText = it },
                            label = { Text("Encrypted Backup JSON Envelope") },
                            modifier = Modifier.fillMaxWidth().height(110.dp).testTag("input_restore_json"),
                            maxLines = 5
                        )
                        if (errorMessage != null) {
                            Text(errorMessage!!, color = AccentRose, style = MaterialTheme.typography.bodySmall)
                        }
                    } else {
                        val p = restorePreview!!
                        Text("Verified Backup Schema v${p.backupVersion}:", fontWeight = FontWeight.Bold, color = AccentTeal)
                        Text("• Projects: ${p.projectCount}  |  Bookmarks: ${p.bookmarkCount}", style = MaterialTheme.typography.bodySmall)
                        Text("• Tasks: ${p.taskCount}  |  Focus Sessions: ${p.focusSessionCount}", style = MaterialTheme.typography.bodySmall)
                        Text("• Medications: ${p.medicineCount}  |  Dose Logs: ${p.medicineLogCount}", style = MaterialTheme.typography.bodySmall)
                        Text("• Habits: ${p.habitCount}  |  Habit Logs: ${p.habitLogCount}", style = MaterialTheme.typography.bodySmall)
                        Text("• Meditations: ${p.meditationCount}", style = MaterialTheme.typography.bodySmall)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text("Restoring runs inside a single atomic transaction and updates matching records.", color = AccentAmber, style = MaterialTheme.typography.labelSmall)
                    }
                }
            },
            confirmButton = {
                if (restorePreview == null) {
                    Button(
                        onClick = {
                            val res = viewModel.previewBackup(backupText, password)
                            res.onSuccess { preview ->
                                restorePreview = preview
                                errorMessage = null
                            }.onFailure { err ->
                                errorMessage = err.message ?: "Decryption failed: Incorrect password or invalid file."
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AccentTeal),
                        modifier = Modifier.testTag("btn_verify_restore")
                    ) {
                        Text("Verify & Preview", color = DeepNavyBackground)
                    }
                } else {
                    Button(
                        onClick = {
                            coroutineScope.launch {
                                try {
                                    viewModel.restoreBackup(restorePreview!!.decryptedJson)
                                    Toast.makeText(context, "Database restored successfully!", Toast.LENGTH_LONG).show()
                                    showRestoreDialog = false
                                    restorePreview = null
                                } catch (e: Exception) {
                                    Toast.makeText(context, "Restore failed: ${e.message}", Toast.LENGTH_LONG).show()
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AccentGreen),
                        modifier = Modifier.testTag("btn_confirm_restore")
                    ) {
                        Text("Confirm & Restore", color = DeepNavyBackground)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showRestoreDialog = false
                    restorePreview = null
                }) { Text("Cancel") }
            },
            containerColor = SurfaceNavy
        )
    }
}

@Composable
private fun DurationSelector(
    label: String,
    currentValue: Int,
    options: List<Int>,
    onSelect: (Int) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = "$label: $currentValue min",
            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
            color = TextSecondaryDark
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEach { opt ->
                val isSel = currentValue == opt
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isSel) AccentBlue else SurfaceNavy)
                        .clickable { onSelect(opt) }
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "$opt",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = if (isSel) DeepNavyBackground else TextPrimaryDark
                    )
                }
            }
        }
    }
}
