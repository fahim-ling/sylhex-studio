package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.Priority
import com.example.data.model.Project
import com.example.data.model.RecurrenceRule
import com.example.data.model.Task
import com.example.ui.theme.*
import com.example.ui.viewmodel.MainViewModel
import com.example.ui.viewmodel.SubScreen
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Primary view filters in the Tasks tab: All Active, Today, Upcoming, Overdue, Completed, Projects.
 */
enum class TaskFilter(val label: String) {
    ALL("All"),
    TODAY("Today"),
    UPCOMING("Upcoming"),
    OVERDUE("Overdue"),
    COMPLETED("Completed"),
    PROJECTS("Projects")
}

/**
 * Sort order options for the filtered task list.
 */
enum class TaskSortOrder(val label: String) {
    PRIORITY("Priority"),
    DUE_DATE("Due Date"),
    NEWEST("Newest"),
    TITLE("A–Z")
}

/**
 * Tasks & Projects screen supporting search, multi-criteria filtering (status view, priority, tag, project),
 * sorting, dedicated Today/Upcoming/Overdue views, and atomic recurring task completion.
 *
 * Live UI behavior:
 * - On Compact phones, renders a single vertical list and navigates straight into full workspaces/editors.
 * - On Medium/Expanded tablets and foldables, shows an adaptive List-Detail split view with a live
 *   Task or Project inspector panel beside the list.
 */
@Composable
fun TasksScreen(
    viewModel: MainViewModel,
    widthClass: SylhexWidthClass = SylhexWidthClass.COMPACT,
    modifier: Modifier = Modifier
) {
    val allTasks by viewModel.allTasks.collectAsState()
    val allProjects by viewModel.activeProjects.collectAsState()

    var activeFilter by remember { mutableStateOf(TaskFilter.ALL) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedPriority by remember { mutableStateOf<Priority?>(null) }
    var selectedTag by remember { mutableStateOf<String?>(null) }
    var selectedProjectId by remember { mutableStateOf<Long?>(null) }
    var sortOrder by remember { mutableStateOf(TaskSortOrder.PRIORITY) }
    var showSortMenu by remember { mutableStateOf(false) }

    var showAddTaskDialog by remember { mutableStateOf(false) }
    var taskToEdit by remember { mutableStateOf<Task?>(null) }
    var showAddProjectDialog by remember { mutableStateOf(false) }
    var selectedTaskIdForPane by remember { mutableStateOf<Long?>(null) }
    var selectedProjectIdForPane by remember { mutableStateOf<Long?>(null) }
    val useTwoPane = widthClass != SylhexWidthClass.COMPACT

    val dayBounds = remember {
        val startCal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val todayStart = startCal.timeInMillis
        val todayEnd = todayStart + 24L * 60L * 60L * 1000L - 1L
        Pair(todayStart, todayEnd)
    }
    val (todayStartMs, todayEndMs) = dayBounds

    // Distinct tags across all tasks for quick multi-criteria tag filtering
    val availableTags = remember(allTasks) {
        allTasks.flatMap { it.tags.split(",") }
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .sorted()
    }

    val projectMap = remember(allProjects) { allProjects.associateBy { it.id } }

    val filteredTasks = remember(
        allTasks, activeFilter, searchQuery, selectedPriority, selectedTag, selectedProjectId, sortOrder, projectMap
    ) {
        allTasks.filter { task ->
            val projectName = task.projectId?.let { projectMap[it]?.name } ?: ""
            val matchesSearch = searchQuery.isBlank() ||
                task.title.contains(searchQuery, ignoreCase = true) ||
                task.description.contains(searchQuery, ignoreCase = true) ||
                task.tags.contains(searchQuery, ignoreCase = true) ||
                projectName.contains(searchQuery, ignoreCase = true)

            val due = task.dueDate
            val matchesView = when (activeFilter) {
                TaskFilter.ALL -> !task.isCompleted
                TaskFilter.TODAY -> !task.isCompleted && (due == null || due in todayStartMs..todayEndMs)
                TaskFilter.UPCOMING -> !task.isCompleted && due != null && due > todayEndMs
                TaskFilter.OVERDUE -> !task.isCompleted && due != null && due < todayStartMs
                TaskFilter.COMPLETED -> task.isCompleted
                TaskFilter.PROJECTS -> true
            }

            val matchesPriority = selectedPriority == null || task.priority == selectedPriority
            val matchesProject = selectedProjectId == null || task.projectId == selectedProjectId
            val taskTags = task.tags.split(",").map { it.trim().lowercase() }
            val matchesTag = selectedTag == null || selectedTag!!.lowercase() in taskTags

            matchesSearch && matchesView && matchesPriority && matchesProject && matchesTag
        }.let { list ->
            when (sortOrder) {
                TaskSortOrder.PRIORITY -> list.sortedWith(
                    compareByDescending<Task> { it.priority.ordinal }.thenBy { it.dueDate ?: Long.MAX_VALUE }
                )
                TaskSortOrder.DUE_DATE -> list.sortedWith(
                    compareBy<Task> { it.dueDate ?: Long.MAX_VALUE }.thenByDescending { it.priority.ordinal }
                )
                TaskSortOrder.NEWEST -> list.sortedByDescending { it.createdAt }
                TaskSortOrder.TITLE -> list.sortedBy { it.title.lowercase() }
            }
        }
    }

    Scaffold(
        containerColor = DeepNavyBackground,
        floatingActionButton = {
            if (activeFilter == TaskFilter.PROJECTS) {
                FloatingActionButton(
                    onClick = { showAddProjectDialog = true },
                    containerColor = AccentTeal,
                    contentColor = DeepNavyBackground,
                    modifier = Modifier.testTag("fab_add_project")
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Add Project")
                }
            } else {
                FloatingActionButton(
                    onClick = { showAddTaskDialog = true },
                    containerColor = AccentBlue,
                    contentColor = DeepNavyBackground,
                    modifier = Modifier.testTag("fab_add_task")
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Add Task")
                }
            }
        }
    ) { padding ->
        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Search + Sort Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search tasks, tags, projects...", color = TextMutedDark) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = TextMutedDark) },
                    trailingIcon = {
                        if (searchQuery.isNotBlank()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear search", tint = TextMutedDark)
                            }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("search_tasks_input"),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AccentBlue,
                        unfocusedBorderColor = SurfaceBorder,
                        focusedContainerColor = SurfaceCard,
                        unfocusedContainerColor = SurfaceCard
                    ),
                    shape = RoundedCornerShape(12.dp)
                )

                if (activeFilter != TaskFilter.PROJECTS) {
                    Box {
                        OutlinedIconButton(
                            onClick = { showSortMenu = true },
                            modifier = Modifier.size(48.dp).testTag("btn_sort_tasks")
                        ) {
                            Icon(Icons.Default.SwapVert, contentDescription = "Sort tasks", tint = AccentBlue)
                        }
                        DropdownMenu(
                            expanded = showSortMenu,
                            onDismissRequest = { showSortMenu = false },
                            containerColor = SurfaceNavy
                        ) {
                            TaskSortOrder.values().forEach { order ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "Sort: ${order.label}",
                                            color = if (sortOrder == order) AccentBlue else TextPrimaryDark
                                        )
                                    },
                                    onClick = {
                                        sortOrder = order
                                        showSortMenu = false
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Primary View Chips (All, Today, Upcoming, Overdue, Completed, Projects)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TaskFilter.values().forEach { filter ->
                    val isSelected = activeFilter == filter
                    FilterChip(
                        selected = isSelected,
                        onClick = { activeFilter = filter },
                        label = { Text(filter.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = AccentBlue,
                            selectedLabelColor = DeepNavyBackground,
                            containerColor = SurfaceCard,
                            labelColor = TextSecondaryDark
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            borderColor = SurfaceBorder,
                            selectedBorderColor = AccentBlue,
                            enabled = true,
                            selected = isSelected
                        ),
                        modifier = Modifier.testTag("chip_filter_${filter.name.lowercase()}")
                    )
                }
            }

            // Multi-criteria Secondary Filter Strip (Priority, Tag, Project)
            if (activeFilter != TaskFilter.PROJECTS) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Priority.values().forEach { prio ->
                        val isSel = selectedPriority == prio
                        FilterChip(
                            selected = isSel,
                            onClick = { selectedPriority = if (isSel) null else prio },
                            label = { Text(prio.name, style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AccentAmber,
                                selectedLabelColor = DeepNavyBackground,
                                containerColor = SurfaceNavy,
                                labelColor = TextMutedDark
                            )
                        )
                    }
                    allProjects.forEach { proj ->
                        val isSel = selectedProjectId == proj.id
                        FilterChip(
                            selected = isSel,
                            onClick = { selectedProjectId = if (isSel) null else proj.id },
                            label = { Text(proj.name, style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AccentTeal,
                                selectedLabelColor = DeepNavyBackground,
                                containerColor = SurfaceNavy,
                                labelColor = TextMutedDark
                            )
                        )
                    }
                    availableTags.forEach { tag ->
                        val isSel = selectedTag == tag
                        FilterChip(
                            selected = isSel,
                            onClick = { selectedTag = if (isSel) null else tag },
                            label = { Text("#$tag", style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AccentBlue.copy(alpha = 0.3f),
                                selectedLabelColor = AccentBlue,
                                containerColor = SurfaceNavy,
                                labelColor = TextMutedDark
                            )
                        )
                    }
                }
            }

            // Content (Single List on Compact; List-Detail two-pane inspector on Medium/Expanded)
            Row(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Box(modifier = Modifier.weight(1.1f).fillMaxHeight()) {
                    if (activeFilter == TaskFilter.PROJECTS) {
                        if (allProjects.isEmpty()) {
                            Box(
                                modifier = Modifier.fillMaxSize().padding(32.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    "No projects yet. Tap + to create a project workspace.",
                                    color = TextMutedDark,
                                    textAlign = TextAlign.Center
                                )
                            }
                        } else {
                            LazyColumn(
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                contentPadding = PaddingValues(bottom = 80.dp)
                            ) {
                                items(allProjects, key = { it.id }) { project ->
                                    ProjectCardItem(
                                        project = project,
                                        onClick = {
                                            if (useTwoPane) {
                                                selectedProjectIdForPane = project.id
                                            } else {
                                                viewModel.pushSubScreen(SubScreen.ProjectDetail(project.id))
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    } else {
                        if (filteredTasks.isEmpty()) {
                            Box(
                                modifier = Modifier.fillMaxSize().padding(32.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = when (activeFilter) {
                                        TaskFilter.COMPLETED -> "No completed tasks match your filters."
                                        TaskFilter.OVERDUE -> "No overdue tasks! You are caught up."
                                        TaskFilter.UPCOMING -> "No upcoming scheduled tasks."
                                        else -> "No tasks match your filters. Tap + to add a task."
                                    },
                                    color = TextMutedDark,
                                    textAlign = TextAlign.Center
                                )
                            }
                        } else {
                            LazyColumn(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                contentPadding = PaddingValues(bottom = 80.dp)
                            ) {
                                items(filteredTasks, key = { it.id }) { task ->
                                    TaskRowItem(
                                        task = task,
                                        projectName = task.projectId?.let { projectMap[it]?.name },
                                        isOverdue = !task.isCompleted && task.dueDate != null && task.dueDate < todayStartMs,
                                        onToggleCompletion = { viewModel.toggleTaskCompletion(task) },
                                        onStartFocus = { viewModel.startFocusForTask(task) },
                                        onEdit = {
                                            if (useTwoPane) {
                                                selectedTaskIdForPane = task.id
                                            } else {
                                                taskToEdit = task
                                            }
                                        },
                                        onDelete = { viewModel.deleteTask(task) }
                                    )
                                }
                            }
                        }
                    }
                }

                if (useTwoPane) {
                    DetailInspectorPane(
                        isProjectsTab = activeFilter == TaskFilter.PROJECTS,
                        selectedTask = filteredTasks.firstOrNull { it.id == selectedTaskIdForPane }
                            ?: allTasks.firstOrNull { it.id == selectedTaskIdForPane },
                        selectedProject = allProjects.firstOrNull { it.id == selectedProjectIdForPane },
                        projectMap = projectMap,
                        onEditTask = { taskToEdit = it },
                        onStartFocusTask = { viewModel.startFocusForTask(it) },
                        onOpenProjectWorkspace = { viewModel.pushSubScreen(SubScreen.ProjectDetail(it.id)) },
                        modifier = Modifier.weight(0.9f).fillMaxHeight().padding(bottom = 16.dp)
                    )
                }
            }
        }
    }

    if (showAddTaskDialog) {
        TaskEditorDialog(
            projects = allProjects,
            onDismiss = { showAddTaskDialog = false },
            onConfirm = { title, desc, prio, due, projId, pomos, tags, recType, recInterval ->
                viewModel.createTask(
                    title = title,
                    description = desc,
                    priority = prio,
                    dueDate = due,
                    projectId = projId,
                    estimatedPomodoros = pomos,
                    tags = tags,
                    recurrenceType = recType,
                    recurrenceInterval = recInterval
                )
                showAddTaskDialog = false
            }
        )
    }

    taskToEdit?.let { editing ->
        TaskEditorDialog(
            existingTask = editing,
            projects = allProjects,
            onDismiss = { taskToEdit = null },
            onConfirm = { title, desc, prio, due, projId, pomos, tags, recType, recInterval ->
                viewModel.updateTask(
                    editing.copy(
                        title = title.trim(),
                        description = desc.trim(),
                        priority = prio,
                        dueDate = due,
                        projectId = projId,
                        estimatedPomodoros = pomos,
                        tags = tags.trim(),
                        recurrenceType = recType,
                        recurrenceInterval = recInterval,
                        nextDueAt = if (recType != RecurrenceRule.NONE) due else null
                    )
                )
                taskToEdit = null
            }
        )
    }

    if (showAddProjectDialog) {
        AddProjectDialog(
            onDismiss = { showAddProjectDialog = false },
            onConfirm = { name, desc, colorHex ->
                viewModel.createProject(name, desc, colorHex)
                showAddProjectDialog = false
            }
        )
    }
}

@Composable
fun TaskRowItem(
    task: Task,
    projectName: String? = null,
    isOverdue: Boolean = false,
    onToggleCompletion: () -> Unit,
    onStartFocus: () -> Unit,
    onEdit: (() -> Unit)? = null,
    onDelete: () -> Unit
) {
    val dateFmt = remember { SimpleDateFormat("MMM d", Locale.getDefault()) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onEdit != null) Modifier.clickable(onClick = onEdit) else Modifier)
            .testTag("task_row_${task.id}"),
        colors = CardDefaults.cardColors(containerColor = SurfaceCard),
        shape = RoundedCornerShape(12.dp),
        border = CardDefaults.outlinedCardBorder().copy(
            brush = androidx.compose.ui.graphics.SolidColor(if (isOverdue) AccentRose.copy(alpha = 0.6f) else SurfaceBorder)
        )
    ) {
        Row(
            modifier = Modifier
                .padding(12.dp)
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Checkbox(
                    checked = task.isCompleted,
                    onCheckedChange = { onToggleCompletion() },
                    colors = CheckboxDefaults.colors(
                        checkedColor = AccentBlue,
                        checkmarkColor = DeepNavyBackground,
                        uncheckedColor = TextMutedDark
                    ),
                    modifier = Modifier
                        .size(48.dp)
                        .semantics {
                            contentDescription = if (task.isCompleted) {
                                "Mark ${task.title} incomplete"
                            } else {
                                "Mark ${task.title} complete"
                            }
                        }
                        .testTag("checkbox_task_${task.id}")
                )

                Column {
                    Text(
                        text = task.title,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = FontWeight.Medium,
                            textDecoration = if (task.isCompleted) TextDecoration.LineThrough else null
                        ),
                        color = if (task.isCompleted) TextMutedDark else TextPrimaryDark
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 4.dp)
                    ) {
                        val prioColor = when (task.priority) {
                            Priority.LOW -> TextMutedDark
                            Priority.MEDIUM -> AccentBlue
                            Priority.HIGH -> AccentAmber
                            Priority.URGENT -> AccentRose
                        }
                        Text(
                            text = task.priority.name,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = prioColor
                        )

                        Text(
                            text = "${task.completedPomodoros}/${task.estimatedPomodoros} pomos",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = TextSecondaryDark
                        )

                        if (task.dueDate != null) {
                            Text(
                                text = if (isOverdue) "Overdue (${dateFmt.format(Date(task.dueDate))})" else dateFmt.format(Date(task.dueDate)),
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = if (isOverdue) AccentRose else TextSecondaryDark
                            )
                        }

                        if (task.recurrenceType != RecurrenceRule.NONE) {
                            val recLabel = when (task.recurrenceType) {
                                RecurrenceRule.DAILY -> "Daily"
                                RecurrenceRule.WEEKLY -> "Weekly"
                                RecurrenceRule.CUSTOM -> "Every ${task.recurrenceInterval}d"
                                RecurrenceRule.NONE -> ""
                            }
                            Text(
                                text = recLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = AccentAmber
                            )
                        }
                    }

                    if (task.tags.isNotBlank() || !projectName.isNullOrBlank()) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(top = 2.dp)
                        ) {
                            if (!projectName.isNullOrBlank()) {
                                Text(
                                    text = projectName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AccentBlue
                                )
                            }
                            if (task.tags.isNotBlank()) {
                                Text(
                                    text = "#${task.tags}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AccentTeal
                                )
                            }
                        }
                    }
                }
            }

            Row {
                if (!task.isCompleted) {
                    IconButton(
                        onClick = onStartFocus,
                        modifier = Modifier.size(48.dp).testTag("btn_start_focus_task_${task.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayCircle,
                            contentDescription = "Start Focus for ${task.title}",
                            tint = AccentBlue
                        )
                    }
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = "Delete ${task.title}",
                        tint = TextMutedDark,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

/**
 * Adaptive detail pane rendered alongside the list on Medium and Expanded screen widths.
 */
@Composable
private fun DetailInspectorPane(
    isProjectsTab: Boolean,
    selectedTask: Task?,
    selectedProject: Project?,
    projectMap: Map<Long, Project>,
    onEditTask: (Task) -> Unit,
    onStartFocusTask: (Task) -> Unit,
    onOpenProjectWorkspace: (Project) -> Unit,
    modifier: Modifier = Modifier
) {
    val dateFmt = remember { SimpleDateFormat("MMM d, yyyy", Locale.getDefault()) }
    Card(
        modifier = modifier.testTag("pane_tasks_detail_inspector"),
        colors = CardDefaults.cardColors(containerColor = SurfaceCard),
        shape = RoundedCornerShape(16.dp),
        border = CardDefaults.outlinedCardBorder().copy(brush = SolidColor(SurfaceBorder))
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (isProjectsTab) {
                if (selectedProject == null) {
                    Text(
                        text = "Select a project on the left to inspect its context or open its full workspace.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMutedDark
                    )
                } else {
                    Text(
                        text = "PROJECT PREVIEW",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
                        color = AccentTeal
                    )
                    Text(
                        text = selectedProject.name,
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = TextPrimaryDark
                    )
                    if (selectedProject.description.isNotBlank()) {
                        Text(selectedProject.description, style = MaterialTheme.typography.bodyMedium, color = TextSecondaryDark)
                    }
                    if (selectedProject.nextStep.isNotBlank()) {
                        Text("Next Step: ${selectedProject.nextStep}", style = MaterialTheme.typography.bodySmall, color = AccentAmber)
                    }
                    if (selectedProject.notes.isNotBlank()) {
                        Text(selectedProject.notes, style = MaterialTheme.typography.bodySmall, color = TextMutedDark, maxLines = 6)
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    Button(
                        onClick = { onOpenProjectWorkspace(selectedProject) },
                        colors = ButtonDefaults.buttonColors(containerColor = AccentTeal),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Text("Open Full Workspace", color = DeepNavyBackground, fontWeight = FontWeight.Bold)
                    }
                }
            } else {
                if (selectedTask == null) {
                    Text(
                        text = "Select a task on the left to inspect notes, recurrence, tags, or start Focus immediately.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMutedDark
                    )
                } else {
                    Text(
                        text = "TASK INSPECTOR",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
                        color = AccentBlue
                    )
                    Text(
                        text = selectedTask.title,
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = TextPrimaryDark
                    )
                    val projName = selectedTask.projectId?.let { projectMap[it]?.name }
                    if (!projName.isNullOrBlank()) {
                        Text("Project: $projName", style = MaterialTheme.typography.labelMedium, color = AccentTeal)
                    }
                    Text(
                        text = "Priority: ${selectedTask.priority.name}  •  Pomodoros: ${selectedTask.completedPomodoros}/${selectedTask.estimatedPomodoros}",
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        color = TextSecondaryDark
                    )
                    if (selectedTask.dueDate != null) {
                        Text(
                            text = "Due: ${dateFmt.format(Date(selectedTask.dueDate))}",
                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                            color = AccentAmber
                        )
                    }
                    if (selectedTask.tags.isNotBlank()) {
                        Text("Tags: #${selectedTask.tags}", style = MaterialTheme.typography.bodySmall, color = AccentBlue)
                    }
                    if (selectedTask.description.isNotBlank()) {
                        HorizontalDivider(color = SurfaceBorder)
                        Text(selectedTask.description, style = MaterialTheme.typography.bodyMedium, color = TextPrimaryDark)
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        if (!selectedTask.isCompleted) {
                            Button(
                                onClick = { onStartFocusTask(selectedTask) },
                                colors = ButtonDefaults.buttonColors(containerColor = AccentBlue),
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) {
                                Text("Start Focus", color = DeepNavyBackground, fontWeight = FontWeight.Bold)
                            }
                        }
                        OutlinedButton(
                            onClick = { onEditTask(selectedTask) },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        ) {
                            Text("Edit Task", color = TextPrimaryDark)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ProjectCardItem(
    project: Project,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("project_item_${project.id}"),
        colors = CardDefaults.cardColors(containerColor = SurfaceCard),
        shape = RoundedCornerShape(14.dp),
        border = CardDefaults.outlinedCardBorder().copy(brush = androidx.compose.ui.graphics.SolidColor(SurfaceBorder))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(AccentTeal)
                    )
                    Text(
                        text = project.name,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = TextPrimaryDark
                    )
                }
                Icon(
                    imageVector = Icons.Default.ChevronRight,
                    contentDescription = "Open Workspace",
                    tint = TextMutedDark
                )
            }

            if (project.description.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = project.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondaryDark
                )
            }

            if (project.nextStep.isNotBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    color = DeepNavyBackground,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.FastForward,
                            contentDescription = null,
                            tint = AccentAmber,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Next: ${project.nextStep}",
                            style = MaterialTheme.typography.labelSmall,
                            color = AccentAmber,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}
