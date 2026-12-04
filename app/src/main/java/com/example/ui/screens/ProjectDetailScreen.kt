package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.ProjectBookmark
import com.example.data.model.ProjectLinkType
import com.example.engine.InsightsCalculator
import com.example.ui.theme.*
import com.example.ui.viewmodel.MainViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Project Workspace screen showing saved Next Step, deterministic Project Focus Analytics &
 * session history, Notes scratchpad, Bookmarks & External Reference URLs CRUD, linked Tasks,
 * and zero-permission SYLHEX Strategist (.json / .md) project export.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectDetailScreen(
    projectId: Long,
    viewModel: MainViewModel,
    modifier: Modifier = Modifier
) {
    BackHandler {
        viewModel.popSubScreen()
    }

    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val allProjects by viewModel.allProjects.collectAsState()
    val allTasks by viewModel.allTasks.collectAsState()
    val allSessions by viewModel.allSessions.collectAsState()
    val deepWorkThreshold by viewModel.deepWorkThresholdMinutes.collectAsState()
    val bookmarks by viewModel.getBookmarksForProject(projectId).collectAsState(initial = emptyList())

    val project = allProjects.firstOrNull { it.id == projectId }

    var notesText by remember(project?.notes) { mutableStateOf(project?.notes ?: "") }
    var nextStepText by remember(project?.nextStep) { mutableStateOf(project?.nextStep ?: "") }
    var hasUnsavedChanges by remember { mutableStateOf(false) }

    var showBookmarkDialog by remember { mutableStateOf(false) }
    var editingBookmark by remember { mutableStateOf<ProjectBookmark?>(null) }

    val projectTasks = remember(allTasks, projectId) {
        allTasks.filter { it.projectId == projectId }
    }
    val analytics = remember(projectId, allSessions, allTasks, deepWorkThreshold) {
        InsightsCalculator.buildProjectAnalytics(
            projectId = projectId,
            allSessions = allSessions,
            allTasks = allTasks,
            deepWorkThresholdMinutes = deepWorkThreshold
        )
    }

    val exportJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val p = project ?: return@rememberLauncherForActivityResult
        if (uri != null) {
            coroutineScope.launch {
                val ok = runCatching {
                    val json = viewModel.buildStrategistJsonExport(p)
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(json.toByteArray(Charsets.UTF_8))
                        } ?: error("Cannot open output stream")
                    }
                }.isSuccess
                Toast.makeText(
                    context,
                    if (ok) "Exported SYLHEX Strategist JSON bundle" else "Export failed",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    val exportMarkdownLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/markdown")
    ) { uri ->
        val p = project ?: return@rememberLauncherForActivityResult
        if (uri != null) {
            coroutineScope.launch {
                val ok = runCatching {
                    val md = viewModel.buildStrategistMarkdownExport(p)
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(md.toByteArray(Charsets.UTF_8))
                        } ?: error("Cannot open output stream")
                    }
                }.isSuccess
                Toast.makeText(
                    context,
                    if (ok) "Exported SYLHEX Strategist Markdown brief" else "Export failed",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    fun openExternalUrl(rawUrl: String) {
        val trimmed = rawUrl.trim()
        val normalized = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else {
            "https://$trimmed"
        }
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(normalized))
            context.startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(context, "No browser app found to open $normalized", Toast.LENGTH_SHORT).show()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(project?.name ?: "Project Workspace") },
                navigationIcon = {
                    IconButton(onClick = { viewModel.popSubScreen() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (project != null) {
                        IconButton(
                            onClick = {
                                viewModel.deleteProject(project)
                                viewModel.popSubScreen()
                            }
                        ) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = "Delete Project", tint = AccentRose)
                        }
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
        if (project == null) {
            Box(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center
            ) {
                Text("Project not found", color = TextMutedDark)
            }
        } else {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.TopCenter
            ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 760.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Next Step Card
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = SurfaceCard),
                    shape = RoundedCornerShape(14.dp),
                    border = CardDefaults.outlinedCardBorder().copy(brush = SolidColor(SurfaceBorder))
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Default.FastForward, contentDescription = null, tint = AccentAmber, modifier = Modifier.size(18.dp))
                            Text(
                                text = "SAVED NEXT STEP (RESUME HERE)",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
                                color = AccentAmber
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = nextStepText,
                            onValueChange = {
                                nextStepText = it
                                hasUnsavedChanges = true
                            },
                            placeholder = { Text("What is the immediate next step when you return to this project?", color = TextMutedDark) },
                            modifier = Modifier.fillMaxWidth().testTag("input_project_next_step"),
                            singleLine = true
                        )
                    }
                }

                // Expanded Project Focus Analytics Card
                Card(
                    modifier = Modifier.fillMaxWidth().testTag("card_project_analytics"),
                    colors = CardDefaults.cardColors(containerColor = SurfaceCard),
                    shape = RoundedCornerShape(14.dp),
                    border = CardDefaults.outlinedCardBorder().copy(brush = SolidColor(SurfaceBorder))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = "PROJECT FOCUS ANALYTICS",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
                            color = AccentBlue
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceAround
                        ) {
                            ProjectMetricCol("${analytics.totalFocusMinutes}m", "Focus Time", AccentBlue)
                            ProjectMetricCol("${analytics.totalSessions}", "Sessions", AccentTeal)
                            ProjectMetricCol("${analytics.completionRatePercent}%", "Completion", AccentGreen)
                            ProjectMetricCol("${analytics.completedTasks}/${analytics.totalTasks}", "Tasks Done", AccentAmber)
                        }
                        HorizontalDivider(color = SurfaceBorder)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Deep Work (>= ${deepWorkThreshold}m): ${analytics.deepWorkSessions} session(s) (${analytics.deepWorkMinutes}m)",
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = TextSecondaryDark
                            )
                            Text(
                                text = "${analytics.completedSessions} ok / ${analytics.interruptedSessions} int",
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = TextMutedDark
                            )
                        }
                    }
                }

                // SYLHEX Strategist Export Bridge
                Card(
                    modifier = Modifier.fillMaxWidth().testTag("card_strategist_export"),
                    colors = CardDefaults.cardColors(containerColor = SurfaceCard),
                    shape = RoundedCornerShape(14.dp),
                    border = CardDefaults.outlinedCardBorder().copy(brush = SolidColor(AccentTeal.copy(alpha = 0.4f)))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Default.IosShare, contentDescription = null, tint = AccentTeal, modifier = Modifier.size(18.dp))
                            Text(
                                text = "EXPORT FOR SYLHEX STRATEGIST",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
                                color = AccentTeal
                            )
                        }
                        Text(
                            text = "Exports project tasks, notes, bookmarks, reference URLs, and focus sessions. Strictly excludes medication, habit, meditation, and prayer logs.",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondaryDark
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val slug = project.name.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "project" }
                            Button(
                                onClick = { exportJsonLauncher.launch("${slug}_strategist.json") },
                                colors = ButtonDefaults.buttonColors(containerColor = AccentTeal),
                                modifier = Modifier.weight(1f).testTag("btn_export_strategist_json")
                            ) {
                                Text("Export .JSON", color = DeepNavyBackground, style = MaterialTheme.typography.labelSmall)
                            }
                            OutlinedButton(
                                onClick = { exportMarkdownLauncher.launch("${slug}_brief.md") },
                                modifier = Modifier.weight(1f).testTag("btn_export_strategist_md")
                            ) {
                                Text("Export .MD Brief", color = AccentTeal, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }

                // Notes Scratchpad
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = SurfaceCard),
                    shape = RoundedCornerShape(14.dp),
                    border = CardDefaults.outlinedCardBorder().copy(brush = SolidColor(SurfaceBorder))
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "PROJECT NOTES & CONTEXT",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
                                color = AccentTeal
                            )
                            if (hasUnsavedChanges) {
                                Button(
                                    onClick = {
                                        viewModel.updateProjectNotes(project, notesText, nextStepText)
                                        hasUnsavedChanges = false
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = AccentBlue),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("btn_save_project_notes")
                                ) {
                                    Text("Save Changes", style = MaterialTheme.typography.labelSmall, color = DeepNavyBackground)
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = notesText,
                            onValueChange = {
                                notesText = it
                                hasUnsavedChanges = true
                            },
                            placeholder = { Text("Record ideas, requirements, constraints, architecture decisions...", color = TextMutedDark) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp).testTag("input_project_notes"),
                            maxLines = 10
                        )
                    }
                }

                // Bookmarks & External Reference URLs Section (Full CRUD)
                Card(
                    modifier = Modifier.fillMaxWidth().testTag("card_project_bookmarks"),
                    colors = CardDefaults.cardColors(containerColor = SurfaceCard),
                    shape = RoundedCornerShape(14.dp),
                    border = CardDefaults.outlinedCardBorder().copy(brush = SolidColor(SurfaceBorder))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "BOOKMARKS & REFERENCE URLS (${bookmarks.size})",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
                                color = AccentBlue
                            )
                            Button(
                                onClick = {
                                    editingBookmark = null
                                    showBookmarkDialog = true
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = AccentBlue),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.heightIn(min = 48.dp).testTag("btn_add_bookmark")
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp), tint = DeepNavyBackground)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Add Link", style = MaterialTheme.typography.labelSmall, color = DeepNavyBackground)
                            }
                        }

                        if (bookmarks.isEmpty()) {
                            Text(
                                text = "Save specs, documentation URLs, repositories, or design links for quick offline reference.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMutedDark
                            )
                        } else {
                            bookmarks.forEach { bm ->
                                Surface(
                                    color = DeepNavyBackground,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { openExternalUrl(bm.url) }
                                        .testTag("bookmark_item_${bm.id}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp).fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Surface(
                                                    color = if (bm.linkType == ProjectLinkType.REFERENCE) AccentTeal.copy(alpha = 0.2f) else AccentBlue.copy(alpha = 0.2f),
                                                    shape = RoundedCornerShape(4.dp)
                                                ) {
                                                    Text(
                                                        text = if (bm.linkType == ProjectLinkType.REFERENCE) "REF" else "BOOKMARK",
                                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                        color = if (bm.linkType == ProjectLinkType.REFERENCE) AccentTeal else AccentBlue,
                                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                                    )
                                                }
                                                Text(
                                                    text = bm.title,
                                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                                    color = TextPrimaryDark
                                                )
                                            }
                                            Text(
                                                text = bm.url,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = AccentBlue,
                                                maxLines = 1
                                            )
                                            if (bm.description.isNotBlank()) {
                                                Text(
                                                    text = bm.description,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = TextMutedDark
                                                )
                                            }
                                        }
                                        Row {
                                            IconButton(
                                                onClick = { openExternalUrl(bm.url) },
                                                modifier = Modifier.size(48.dp)
                                            ) {
                                                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = "Open ${bm.title}", tint = AccentBlue, modifier = Modifier.size(18.dp))
                                            }
                                            IconButton(
                                                onClick = {
                                                    editingBookmark = bm
                                                    showBookmarkDialog = true
                                                },
                                                modifier = Modifier.size(48.dp)
                                            ) {
                                                Icon(Icons.Default.Edit, contentDescription = "Edit ${bm.title}", tint = TextSecondaryDark, modifier = Modifier.size(18.dp))
                                            }
                                            IconButton(
                                                onClick = { viewModel.deleteProjectBookmark(bm) },
                                                modifier = Modifier.size(48.dp)
                                            ) {
                                                Icon(Icons.Default.DeleteOutline, contentDescription = "Delete ${bm.title}", tint = AccentRose, modifier = Modifier.size(18.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Associated Focus Session History
                Card(
                    modifier = Modifier.fillMaxWidth().testTag("card_project_session_history"),
                    colors = CardDefaults.cardColors(containerColor = SurfaceCard),
                    shape = RoundedCornerShape(14.dp),
                    border = CardDefaults.outlinedCardBorder().copy(brush = SolidColor(SurfaceBorder))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "FOCUS SESSION HISTORY (${analytics.recentSessions.size})",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
                            color = AccentBlue
                        )
                        if (analytics.recentSessions.isEmpty()) {
                            Text(
                                text = "No focus sessions linked to this project yet.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMutedDark
                            )
                        } else {
                            val sdf = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }
                            analytics.recentSessions.forEach { session ->
                                val mins = session.elapsedDurationSec / 60
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = session.intention.ifBlank { "Focus round (${InsightsCalculator.normalizePresetLabel(session)})" },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = TextPrimaryDark,
                                            maxLines = 1
                                        )
                                        Text(
                                            text = "${sdf.format(Date(session.startTime))} • ${InsightsCalculator.normalizePresetLabel(session)}",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                            color = TextMutedDark
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = "${mins}m",
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                fontWeight = FontWeight.Bold,
                                                fontFeatureSettings = "tnum"
                                            ),
                                            color = if (session.isCompleted) AccentGreen else AccentRose
                                        )
                                        Text(
                                            text = if (session.isCompleted) {
                                                "Completed"
                                            } else {
                                                "Interrupted (${session.interruptionMinuteOffset ?: mins}m)"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (session.isCompleted) AccentGreen else AccentRose
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Associated Tasks
                Text(
                    text = "ASSOCIATED TASKS (${projectTasks.size})",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
                    color = TextMutedDark
                )

                if (projectTasks.isEmpty()) {
                    Text("No tasks linked to this project yet.", style = MaterialTheme.typography.bodySmall, color = TextMutedDark)
                } else {
                    projectTasks.forEach { task ->
                        TaskRowItem(
                            task = task,
                            onToggleCompletion = { viewModel.toggleTaskCompletion(task) },
                            onStartFocus = { viewModel.startFocusForTask(task) },
                            onDelete = { viewModel.deleteTask(task) }
                        )
                    }
                }
            }
            }
        }
    }

    if (showBookmarkDialog) {
        BookmarkEditorDialog(
            existing = editingBookmark,
            onDismiss = { showBookmarkDialog = false },
            onConfirm = { title, url, desc, type ->
                viewModel.saveProjectBookmark(
                    projectId = projectId,
                    title = title,
                    url = url,
                    description = desc,
                    linkType = type,
                    existingId = editingBookmark?.id ?: 0L
                )
                showBookmarkDialog = false
            }
        )
    }
}

@Composable
private fun ProjectMetricCol(value: String, label: String, color: androidx.compose.ui.graphics.Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.Bold,
                fontFeatureSettings = "tnum"
            ),
            color = color
        )
        Text(label, style = MaterialTheme.typography.labelSmall, color = TextMutedDark)
    }
}

@Composable
private fun BookmarkEditorDialog(
    existing: ProjectBookmark?,
    onDismiss: () -> Unit,
    onConfirm: (title: String, url: String, description: String, type: ProjectLinkType) -> Unit
) {
    var title by remember { mutableStateOf(existing?.title ?: "") }
    var url by remember { mutableStateOf(existing?.url ?: "") }
    var description by remember { mutableStateOf(existing?.description ?: "") }
    var linkType by remember { mutableStateOf(existing?.linkType ?: ProjectLinkType.BOOKMARK) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Add Project Link" else "Edit Project Link") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = linkType == ProjectLinkType.BOOKMARK,
                        onClick = { linkType = ProjectLinkType.BOOKMARK },
                        label = { Text("Bookmark") }
                    )
                    FilterChip(
                        selected = linkType == ProjectLinkType.REFERENCE,
                        onClick = { linkType = ProjectLinkType.REFERENCE },
                        label = { Text("Reference URL") }
                    )
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Title *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("input_bookmark_title")
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("URL * (e.g. https://...)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("input_bookmark_url")
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("Description (Optional)") },
                    modifier = Modifier.fillMaxWidth().testTag("input_bookmark_desc")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (title.isNotBlank() && url.isNotBlank()) {
                        onConfirm(title, url, description, linkType)
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = AccentBlue),
                modifier = Modifier.testTag("btn_confirm_bookmark")
            ) {
                Text("Save Link", color = DeepNavyBackground)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
        containerColor = SurfaceNavy
    )
}
