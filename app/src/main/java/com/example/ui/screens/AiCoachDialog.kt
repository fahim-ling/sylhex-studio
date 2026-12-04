package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.AiCoachService
import com.example.ui.theme.*
import com.example.ui.viewmodel.MainViewModel

/**
 * SYLHEX AI Modal Bottom Sheet launched from the top-right Sparkle icon while keeping
 * bottom navigation strictly at 5 tabs.
 *
 * Why this design exists:
 * - Zero cloud/LLM network calls: analyzes only local Room FocusSession/Task/Project records
 *   using deterministic rules, clearly badged "On-Device Deterministic Analysis".
 * - Uses full-width [ModalBottomSheet] + [FlowRow] instead of a narrow `AlertDialog` so prompt
 *   chips and preset/intention action buttons never crush into vertical single-letter columns.
 * - Enforces an honest sparse-data guard when `n < 5` WORK sessions exist.
 *
 * Live UI behavior:
 * - Opens smoothly from the bottom with full horizontal breathing room, wrapping tactical chips
 *   cleanly and providing spacious 1-tap "Apply Suggested Preset" and "Use Suggested Intention" buttons.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AiCoachDialog(
    viewModel: MainViewModel,
    onDismiss: () -> Unit
) {
    val allSessions by viewModel.allSessions.collectAsState()
    val activeTasks by viewModel.activeTasks.collectAsState()
    val activeProjects by viewModel.activeProjects.collectAsState()

    val report = remember(allSessions, activeTasks, activeProjects) {
        AiCoachService.analyzePatterns(
            allSessions = allSessions,
            activeTasks = activeTasks,
            activeProjects = activeProjects
        )
    }

    var userQuery by remember { mutableStateOf("") }
    var coachResponse by remember { mutableStateOf<String?>(null) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SurfaceNavy,
        contentColor = TextPrimaryDark,
        dragHandle = { BottomSheetDefaults.DragHandle(color = SurfaceBorder) }
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header Row + Privacy Badge
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = AccentBlue)
                        Text(
                            text = "SYLHEX AI Coach",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = TextPrimaryDark
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close SYLHEX AI Coach",
                            tint = TextMutedDark
                        )
                    }
                }

                Surface(
                    color = AccentTeal.copy(alpha = 0.15f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.testTag("badge_on_device_ai")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Default.Lock, contentDescription = null, tint = AccentTeal, modifier = Modifier.size(14.dp))
                        Text(
                            text = "On-Device Deterministic Analysis • Zero Network",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = AccentTeal
                        )
                    }
                }

                // Honest Sparse-Data Guard or Deterministic Pattern Summary
                if (!report.hasEnoughData) {
                    Surface(
                        color = SurfaceCard,
                        shape = RoundedCornerShape(12.dp),
                        border = CardDefaults.outlinedCardBorder().copy(brush = SolidColor(AccentAmber.copy(alpha = 0.5f))),
                        modifier = Modifier.fillMaxWidth().testTag("card_sparse_data_guard")
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(Icons.Default.Info, contentDescription = null, tint = AccentAmber, modifier = Modifier.size(20.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "Building Baseline (n = ${report.sampleSize} / ${AiCoachService.MIN_SAMPLE_SIZE})",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = AccentAmber
                                )
                                Text(
                                    text = "Complete ${report.sessionsNeeded} more focus session${if (report.sessionsNeeded == 1) "" else "s"} so SYLHEX AI has enough real data to compare time windows and presets without guessing.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondaryDark
                                )
                            }
                        }
                    }
                } else {
                    Card(
                        modifier = Modifier.fillMaxWidth().testTag("card_ai_patterns"),
                        colors = CardDefaults.cardColors(containerColor = SurfaceCard),
                        shape = RoundedCornerShape(12.dp),
                        border = CardDefaults.outlinedCardBorder().copy(brush = SolidColor(SurfaceBorder))
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "DETECTED FOCUS PATTERNS (n = ${report.sampleSize})",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = AccentBlue
                            )
                            report.bestTimeWindow?.let { w ->
                                PatternLine(
                                    label = "Best Window",
                                    value = "${w.window.label} (${w.completionRatePercent}% complete, n = ${w.sessionCount})"
                                )
                            }
                            val p25Text = report.preset25Stats?.let { "${it.completionRatePercent}% (n=${it.totalSessions})" } ?: "No data"
                            val p50Text = report.preset50Stats?.let { "${it.completionRatePercent}% (n=${it.totalSessions})" } ?: "No data"
                            PatternLine(
                                label = "25/5 vs 50/10",
                                value = "25/5: $p25Text • 50/10: $p50Text"
                            )
                            PatternLine(
                                label = "Avg Interruption",
                                value = if (report.avgInterruptionMinuteOffset != null) {
                                    "Minute ${report.avgInterruptionMinuteOffset} (n = ${report.interruptedSampleSize})"
                                } else {
                                    "0 interruptions recorded"
                                }
                            )
                            report.topProjectName?.let { name ->
                                PatternLine(
                                    label = "Top Project",
                                    value = "$name (${report.topProjectMinutes}m, n = ${report.topProjectSessions})"
                                )
                            }
                        }
                    }
                }

                // Recommended Actions (1-tap Preset & Intention with adaptive full-width spacing)
                Card(
                    modifier = Modifier.fillMaxWidth().testTag("card_ai_recommendations"),
                    colors = CardDefaults.cardColors(containerColor = SurfaceCard),
                    shape = RoundedCornerShape(12.dp),
                    border = CardDefaults.outlinedCardBorder().copy(brush = SolidColor(AccentBlue.copy(alpha = 0.4f)))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Default.Bolt, contentDescription = null, tint = AccentAmber, modifier = Modifier.size(16.dp))
                            Text(
                                text = "RECOMMENDED NEXT ACTION",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = AccentAmber
                            )
                        }
                        Text(
                            text = "Preset: ${report.suggestedPresetLabel}",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = TextPrimaryDark
                        )
                        Text(
                            text = report.suggestedPresetRationale,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondaryDark
                        )
                        Text(
                            text = "Suggested Intention: \"${report.suggestedIntention}\"",
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                            color = AccentTeal
                        )

                        // What: Responsive action bar placing buttons side-by-side on wide sheets or stacked cleanly on narrow phones.
                        // Why: Prevents cramped 3-line wrapped button pills while keeping labels single-line and legible.
                        // Live UI behavior: Both 1-tap actions read cleanly without truncation or vertical cramping.
                        BoxWithConstraints(modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                            val useRow = maxWidth >= 420.dp
                            if (useRow) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Button(
                                        onClick = { viewModel.applyAiSuggestedPreset(report) },
                                        colors = ButtonDefaults.buttonColors(containerColor = AccentBlue),
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("btn_ai_apply_preset")
                                    ) {
                                        Text(
                                            text = "Apply Suggested Preset",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = DeepNavyBackground,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            viewModel.applyAiSuggestedIntention(report)
                                            onDismiss()
                                        },
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("btn_ai_use_intention")
                                    ) {
                                        Text(
                                            text = "Use Suggested Intention",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = AccentTeal,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            } else {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Button(
                                        onClick = { viewModel.applyAiSuggestedPreset(report) },
                                        colors = ButtonDefaults.buttonColors(containerColor = AccentBlue),
                                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("btn_ai_apply_preset")
                                    ) {
                                        Text(
                                            text = "Apply Suggested Preset",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = DeepNavyBackground,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            viewModel.applyAiSuggestedIntention(report)
                                            onDismiss()
                                        },
                                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("btn_ai_use_intention")
                                    ) {
                                        Text(
                                            text = "Use Suggested Intention",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = AccentTeal,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Quick Deterministic Tactical Coach Q&A with FlowRow wrapping
                Text(
                    text = "TACTICAL CHECK-IN PROMPTS",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = TextMutedDark
                )
                // What: FlowRow wrapping quick-prompt chips horizontally across lines.
                // Why: Replaces rigid Row that crushed 3 prompt labels into vertical 1-letter columns.
                // Live UI behavior: Chips wrap gracefully across rows at all font scales with >= 48dp touch height.
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("Break down task", "I feel distracted", "Overcoming inertia").forEach { q ->
                        SuggestionChip(
                            onClick = {
                                userQuery = q
                                coachResponse = AiCoachService.consultDeterministicCoach(q, report, activeTasks)
                            },
                            label = {
                                Text(
                                    text = q,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = AccentTeal,
                                    maxLines = 1
                                )
                            },
                            colors = SuggestionChipDefaults.suggestionChipColors(containerColor = SurfaceCard),
                            border = SuggestionChipDefaults.suggestionChipBorder(enabled = true, borderColor = SurfaceBorder),
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }

                OutlinedTextField(
                    value = userQuery,
                    onValueChange = { userQuery = it },
                    placeholder = { Text("Ask deterministic coach...", color = TextMutedDark) },
                    modifier = Modifier.fillMaxWidth().testTag("input_ai_query"),
                    singleLine = false,
                    maxLines = 3
                )

                if (coachResponse != null) {
                    Surface(
                        color = DeepNavyBackground,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = coachResponse!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimaryDark,
                            lineHeight = 19.sp,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 12.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Close")
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val prompt = userQuery.ifBlank { "overview" }
                            coachResponse = AiCoachService.consultDeterministicCoach(prompt, report, activeTasks)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AccentBlue),
                        modifier = Modifier.heightIn(min = 48.dp).testTag("btn_send_ai_query")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(16.dp), tint = DeepNavyBackground)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Analyze", color = DeepNavyBackground, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun PatternLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = TextMutedDark)
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum"
            ),
            color = TextPrimaryDark
        )
    }
}
