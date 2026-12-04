package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.SylhexApplication
import com.example.data.model.*
import com.example.data.repository.CustomTrack
import com.example.data.repository.PrayerFocusPolicy
import com.example.engine.*
import com.example.service.AlarmScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

/**
 * Top-level 5-tab navigation destinations preserved across v1.0 and v2.0.
 */
enum class AppTab { FOCUS, TASKS, RHYTHM, LISTENING, INSIGHTS }

/**
 * In-app secondary screens navigated via the ViewModel backstack.
 */
sealed class SubScreen {
    object None : SubScreen()
    data class ProjectDetail(val projectId: Long) : SubScreen()
    object MedicineManager : SubScreen()
    object MeditationTimer : SubScreen()
    object HabitTracker : SubScreen()
    object PrayerTimes : SubScreen()
    object EncryptedBackup : SubScreen()
    object Settings : SubScreen()
    object AiCoach : SubScreen()
}

/**
 * Primary ViewModel coordinating Room repositories, DataStore preferences,
 * application-scoped [FocusSessionController], [AudioPlaybackController], and local alarms.
 */
class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as SylhexApplication
    val focusSessionController = app.focusSessionController
    val audioPlaybackController = app.audioPlaybackController
    val focusShieldManager = app.focusShieldManager
    private val prefsRepo = app.preferencesRepository
    private val focusRepo = app.focusRepository
    private val taskRepo = app.taskRepository
    private val medicineRepo = app.medicineRepository
    private val rhythmRepo = app.rhythmRepository
    val database = app.database

    // Navigation State
    private val _currentTab = MutableStateFlow(AppTab.FOCUS)
    val currentTab: StateFlow<AppTab> = _currentTab.asStateFlow()

    private val _navigationStack = MutableStateFlow<List<SubScreen>>(emptyList())
    val activeSubScreen: StateFlow<SubScreen> = _navigationStack.map { it.lastOrNull() ?: SubScreen.None }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SubScreen.None)

    fun navigateToTab(tab: AppTab) {
        _currentTab.value = tab
        _navigationStack.value = emptyList()
    }

    fun pushSubScreen(screen: SubScreen) {
        _navigationStack.value = _navigationStack.value + screen
    }

    fun popSubScreen(): Boolean {
        val current = _navigationStack.value
        return if (current.isNotEmpty()) {
            _navigationStack.value = current.dropLast(1)
            true
        } else {
            false
        }
    }

    // Application-scoped Timer & Audio State
    val timerState: StateFlow<TimerState> = focusSessionController.timerState
    val playbackState: StateFlow<PlaybackState> = audioPlaybackController.playbackState

    // DataStore Preferences
    val prayerModuleEnabled: StateFlow<Boolean> = prefsRepo.prayerModuleEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val prayerFocusPolicy: StateFlow<PrayerFocusPolicy> = prefsRepo.prayerFocusPolicy
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), PrayerFocusPolicy.NOTIFY_ONLY)

    val deepWorkThresholdMinutes: StateFlow<Int> = prefsRepo.deepWorkThresholdMinutes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 25)

    val focusShieldEnabled: StateFlow<Boolean> = prefsRepo.focusShieldEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val coupledSoundId: StateFlow<String?> = prefsRepo.coupledSoundId
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val autoPlayCoupledSound: StateFlow<Boolean> = prefsRepo.autoPlayCoupledSound
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val customTracks: StateFlow<List<CustomTrack>> = prefsRepo.customTracks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Tasks, Projects & Project Bookmarks
    val allTasks: StateFlow<List<Task>> = taskRepo.allTasks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeTasks: StateFlow<List<Task>> = taskRepo.activeTasks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allProjects: StateFlow<List<Project>> = taskRepo.allProjects
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeProjects: StateFlow<List<Project>> = taskRepo.activeProjects
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun getBookmarksForProject(projectId: Long): Flow<List<ProjectBookmark>> =
        taskRepo.getBookmarksForProject(projectId)

    // Focus Sessions
    val allSessions: StateFlow<List<FocusSession>> = focusRepo.allSessions
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Medicines
    val activeMedicines: StateFlow<List<Medicine>> = medicineRepo.activeMedicines
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allMedicines: StateFlow<List<Medicine>> = medicineRepo.allMedicines
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allMedicineLogs: StateFlow<List<MedicineLog>> = medicineRepo.allLogs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Habits & Meditation
    val allHabits: StateFlow<List<Habit>> = rhythmRepo.allHabits
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allHabitLogs: StateFlow<List<HabitLog>> = rhythmRepo.allHabitLogs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun getLogsForHabit(habitId: Long): Flow<List<HabitLog>> =
        rhythmRepo.getLogsForHabit(habitId)

    val allMeditationLogs: StateFlow<List<MeditationLog>> = rhythmRepo.allMeditationLogs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Prayer State (backed by DataStore)
    val selectedCity: StateFlow<String> = prefsRepo.prayerCity
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "Cairo")

    val prayerMethod: StateFlow<CalculationMethod> = prefsRepo.prayerMethod
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CalculationMethod.MWL)

    val asrMethod: StateFlow<AsrMethod> = prefsRepo.asrMethod
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AsrMethod.STANDARD)

    val currentPrayerSchedule: StateFlow<PrayerSchedule> = combine(selectedCity, prayerMethod, asrMethod) { city, method, asr ->
        val preset = PrayerTimeCalculator.POPULAR_CITIES.firstOrNull { it.name == city }
            ?: PrayerTimeCalculator.POPULAR_CITIES[2]
        PrayerTimeCalculator.calculate(
            calendar = Calendar.getInstance(),
            latitude = preset.lat,
            longitude = preset.lng,
            timezoneHours = preset.timezoneHours,
            method = method,
            asrMethod = asr
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        PrayerTimeCalculator.calculate(
            latitude = 30.0444,
            longitude = 31.2357,
            timezoneHours = 2.0
        )
    )

    fun setPrayerModuleEnabled(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            prefsRepo.setPrayerModuleEnabled(enabled)
            AlarmScheduler.reschedulePrayerAlarms(
                context = app,
                enabled = enabled,
                cityName = selectedCity.value,
                method = prayerMethod.value,
                asrMethod = asrMethod.value
            )
        }
    }

    fun setPrayerFocusPolicy(policy: PrayerFocusPolicy) {
        viewModelScope.launch(Dispatchers.IO) {
            prefsRepo.setPrayerFocusPolicy(policy)
        }
    }

    fun setDeepWorkThresholdMinutes(minutes: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            prefsRepo.setDeepWorkThresholdMinutes(minutes)
        }
    }

    fun setFocusShieldEnabled(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            prefsRepo.setFocusShieldEnabled(enabled)
            if (!enabled) {
                focusShieldManager.restorePreviousFilterIfSaved()
            }
        }
    }

    fun setCoupledSound(soundId: String?, autoPlay: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            prefsRepo.setCoupledSound(soundId, autoPlay)
        }
    }

    fun applyAiSuggestedPreset(report: SylhexAiReport) {
        val current = timerState.value
        focusSessionController.updateSettings(
            workMin = report.suggestedWorkMinutes,
            shortBreakMin = report.suggestedShortBreakMinutes,
            longBreakMin = report.suggestedLongBreakMinutes,
            rounds = report.suggestedRounds,
            autoTransition = current.autoTransition,
            sound = current.soundEnabled,
            vibration = current.vibrationEnabled
        )
    }

    fun applyAiSuggestedIntention(report: SylhexAiReport) {
        focusSessionController.setIntentionOnly(report.suggestedIntention)
        navigateToTab(AppTab.FOCUS)
    }

    fun updatePrayerSettings(cityName: String, method: CalculationMethod, asr: AsrMethod) {
        viewModelScope.launch(Dispatchers.IO) {
            prefsRepo.setPrayerSettings(cityName, method, asr)
            AlarmScheduler.reschedulePrayerAlarms(
                context = app,
                enabled = prayerModuleEnabled.value,
                cityName = cityName,
                method = method,
                asrMethod = asr
            )
        }
    }

    // Task Actions
    fun createTask(
        title: String,
        description: String = "",
        priority: Priority = Priority.MEDIUM,
        dueDate: Long? = null,
        projectId: Long? = null,
        estimatedPomodoros: Int = 1,
        tags: String = "",
        recurrenceType: RecurrenceRule = RecurrenceRule.NONE,
        recurrenceInterval: Int = 1
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val cleanInterval = recurrenceInterval.coerceAtLeast(1)
            val resolvedDue = dueDate ?: if (recurrenceType != RecurrenceRule.NONE) System.currentTimeMillis() else null
            taskRepo.saveTask(
                Task(
                    title = title.trim(),
                    description = description.trim(),
                    priority = priority,
                    dueDate = resolvedDue,
                    projectId = projectId,
                    estimatedPomodoros = estimatedPomodoros.coerceAtLeast(1),
                    tags = tags.trim(),
                    recurrenceType = recurrenceType,
                    recurrenceInterval = cleanInterval,
                    nextDueAt = if (recurrenceType != RecurrenceRule.NONE) resolvedDue else null
                )
            )
        }
    }

    fun updateTask(task: Task) {
        viewModelScope.launch(Dispatchers.IO) {
            taskRepo.updateTask(task)
        }
    }

    fun toggleTaskCompletion(task: Task) {
        viewModelScope.launch(Dispatchers.IO) {
            // Uses Room @Transaction so rapid double-taps cannot generate duplicate recurring tasks.
            taskRepo.toggleTaskCompletionAtomically(task.id)
        }
    }

    fun deleteTask(task: Task) {
        viewModelScope.launch(Dispatchers.IO) {
            taskRepo.deleteTask(task)
        }
    }

    // Project Actions
    fun createProject(name: String, description: String = "", colorHex: String = "#38BDF8") {
        viewModelScope.launch(Dispatchers.IO) {
            taskRepo.saveProject(
                Project(
                    name = name.trim(),
                    description = description.trim(),
                    colorHex = colorHex
                )
            )
        }
    }

    fun updateProjectNotes(project: Project, notes: String, nextStep: String) {
        viewModelScope.launch(Dispatchers.IO) {
            taskRepo.updateProject(
                project.copy(
                    notes = notes,
                    nextStep = nextStep,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    fun deleteProject(project: Project) {
        viewModelScope.launch(Dispatchers.IO) {
            taskRepo.deleteProject(project)
        }
    }

    // Project Bookmark & Reference URL CRUD
    fun saveProjectBookmark(
        projectId: Long,
        title: String,
        url: String,
        description: String,
        linkType: ProjectLinkType,
        existingId: Long = 0L
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val bookmark = ProjectBookmark(
                id = existingId,
                projectId = projectId,
                title = title.trim(),
                url = url.trim(),
                description = description.trim(),
                linkType = linkType
            )
            if (existingId > 0L) {
                taskRepo.updateBookmark(bookmark)
            } else {
                taskRepo.saveBookmark(bookmark)
            }
        }
    }

    fun deleteProjectBookmark(bookmark: ProjectBookmark) {
        viewModelScope.launch(Dispatchers.IO) {
            taskRepo.deleteBookmark(bookmark)
        }
    }

    // Start Focus Session for a specific Task
    fun startFocusForTask(task: Task) {
        focusSessionController.startSession(
            sessionType = SessionType.WORK,
            durationSec = focusSessionController.getWorkDurationSec(),
            intention = task.title,
            taskId = task.id,
            projectId = task.projectId
        )
        navigateToTab(AppTab.FOCUS)
    }

    // Medicine Actions
    fun saveMedicine(
        existingId: Long = 0L,
        name: String,
        dosage: String,
        notes: String = "",
        reminderTimes: String = "08:00",
        daysOfWeek: String = "1,2,3,4,5,6,7",
        startDate: Long = System.currentTimeMillis(),
        endDate: Long? = null,
        isActive: Boolean = true,
        supply: Int? = null,
        refillThreshold: Int? = null
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            medicineRepo.saveMedicine(
                Medicine(
                    id = existingId,
                    name = name.trim(),
                    dosageInstructions = dosage.trim(),
                    notes = notes.trim(),
                    reminderTimes = reminderTimes.trim().ifBlank { "08:00" },
                    daysOfWeek = daysOfWeek.ifBlank { "1,2,3,4,5,6,7" },
                    startDate = startDate,
                    endDate = endDate,
                    isActive = isActive,
                    remainingSupply = supply,
                    refillThreshold = refillThreshold,
                    notifyEnabled = isActive
                )
            )
            val allMeds = medicineRepo.getAllMedicinesSync()
            AlarmScheduler.rescheduleAllMedicationAlarms(app, allMeds)
        }
    }

    fun toggleMedicineActive(medicine: Medicine) {
        viewModelScope.launch(Dispatchers.IO) {
            val updated = medicine.copy(
                isActive = !medicine.isActive,
                notifyEnabled = !medicine.isActive
            )
            medicineRepo.updateMedicine(updated)
            val allMeds = medicineRepo.getAllMedicinesSync()
            AlarmScheduler.rescheduleAllMedicationAlarms(app, allMeds)
        }
    }

    fun logDose(medicine: Medicine, action: DoseAction, scheduledSlot: String? = null, notes: String = "") {
        viewModelScope.launch(Dispatchers.IO) {
            val todayPrefix = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
            val timePart = scheduledSlot ?: SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
            val slotKey = if (timePart.startsWith(todayPrefix)) timePart else "$todayPrefix $timePart"
            medicineRepo.recordDoseLog(
                MedicineLog(
                    medicineId = medicine.id,
                    scheduledTime = slotKey,
                    action = action,
                    notes = notes.trim()
                )
            )
        }
    }

    fun deleteMedicine(medicine: Medicine) {
        viewModelScope.launch(Dispatchers.IO) {
            medicineRepo.deleteMedicine(medicine)
            AlarmScheduler.cancelMedicationAlarms(app, medicine.id)
        }
    }

    // Habit Actions
    fun createHabit(title: String, type: HabitType, notes: String = "", triggerNotes: String = "") {
        viewModelScope.launch(Dispatchers.IO) {
            rhythmRepo.saveHabit(
                Habit(
                    title = title.trim(),
                    habitType = type,
                    notes = notes.trim(),
                    triggerNotes = triggerNotes.trim()
                )
            )
        }
    }

    fun checkInHabit(habit: Habit, notes: String = "", cravingIntensity: Int = 0, isCompleted: Boolean = true) {
        viewModelScope.launch(Dispatchers.IO) {
            val todayStr = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
            rhythmRepo.recordHabitCheckIn(
                HabitLog(
                    habitId = habit.id,
                    dateStr = todayStr,
                    isCompleted = isCompleted,
                    notes = notes.trim(),
                    cravingIntensity = cravingIntensity
                )
            )
        }
    }

    fun deleteHabit(habit: Habit) {
        viewModelScope.launch(Dispatchers.IO) {
            rhythmRepo.deleteHabit(habit)
        }
    }

    // Meditation Action
    fun logMeditation(durationMinutes: Int, reflection: String) {
        viewModelScope.launch(Dispatchers.IO) {
            rhythmRepo.recordMeditation(
                MeditationLog(
                    durationMinutes = durationMinutes,
                    reflection = reflection.trim()
                )
            )
        }
    }

    // Listening Studio Local Tracks (30-track maximum enforced)
    suspend fun importLocalTrack(uriString: String, title: String): Boolean {
        return audioPlaybackController.importLocalTrack(uriString, title)
    }

    fun removeLocalTrack(uriString: String) {
        viewModelScope.launch(Dispatchers.IO) {
            if (playbackState.value.currentTrackUri == uriString) {
                audioPlaybackController.stopAll()
            }
            prefsRepo.removeCustomTrack(uriString)
        }
    }

    // SYLHEX Strategist Project Export (strictly excludes medical, habit, meditation & prayer logs)
    suspend fun buildStrategistJsonExport(project: Project): String {
        val tasks = allTasks.value.filter { it.projectId == project.id }
        val bookmarks = database.projectBookmarkDao().getBookmarksForProjectSync(project.id)
        val sessions = database.focusSessionDao().getAllSessionsSync().filter { it.projectId == project.id }
        return StrategistExporter.buildJsonBundle(
            project = project,
            tasks = tasks,
            bookmarks = bookmarks,
            sessions = sessions
        )
    }

    suspend fun buildStrategistMarkdownExport(project: Project): String {
        val tasks = allTasks.value.filter { it.projectId == project.id }
        val bookmarks = database.projectBookmarkDao().getBookmarksForProjectSync(project.id)
        val sessions = database.focusSessionDao().getAllSessionsSync().filter { it.projectId == project.id }
        return StrategistExporter.buildMarkdownBrief(
            project = project,
            tasks = tasks,
            bookmarks = bookmarks,
            sessions = sessions
        )
    }

    // Backup & Restore
    suspend fun exportEncryptedBackup(password: String): String {
        return BackupCryptoManager.createEncryptedBackup(database, password.toCharArray())
    }

    fun previewBackup(backupText: String, password: String): Result<BackupPreview> {
        return BackupCryptoManager.previewBackup(backupText, password.toCharArray())
    }

    suspend fun restoreBackup(decryptedJson: String) {
        BackupCryptoManager.restoreFromDecryptedJson(database, decryptedJson)
        val meds = medicineRepo.getAllMedicinesSync()
        AlarmScheduler.rescheduleAllMedicationAlarms(app, meds)
    }
}
