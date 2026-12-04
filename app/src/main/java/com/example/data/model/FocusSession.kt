package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Pomodoro session phase types shown on the circular timer badge and notifications.
 */
enum class SessionType { WORK, SHORT_BREAK, LONG_BREAK }

/**
 * Persisted Focus or Break session record in Room.
 * v2 adds `presetType` (e.g. "25/5", "50/10", "CUSTOM") and `interruptionMinuteOffset`
 * so on-device Insights and SYLHEX AI compute accurate completion and interruption trends.
 */
@Entity(tableName = "focus_sessions")
data class FocusSession(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val taskId: Long? = null,
    val projectId: Long? = null,
    val sessionType: SessionType = SessionType.WORK,
    val targetDurationSec: Int,
    val elapsedDurationSec: Int,
    val intention: String = "",
    val isCompleted: Boolean = true,
    val isInterrupted: Boolean = false,
    val interruptionReason: String? = null,
    val presetType: String = "CUSTOM",
    val interruptionMinuteOffset: Int? = null,
    val startTime: Long,
    val endTime: Long
)
