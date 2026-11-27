package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.model.AppCategory
import com.example.data.model.FocusScheduleEntity
import com.example.nativebridge.FocusRuleEvaluator
import com.example.ui.viewmodel.UiState

@Composable
fun SchedulesScreen(
    schedulesState: UiState<List<FocusScheduleEntity>>,
    onSaveSchedule: (
        existingId: String?,
        title: String,
        startHour: Int,
        startMinute: Int,
        endHour: Int,
        endMinute: Int,
        daysOfWeek: List<Int>,
        strictMode: Boolean,
        enabled: Boolean,
        targetCategories: List<AppCategory>
    ) -> Unit,
    onToggleSchedule: (String, Boolean) -> Unit,
    onDeleteSchedule: (String) -> Unit
) {
    var editingSchedule by remember { mutableStateOf<FocusScheduleEntity?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }

    if (showCreateDialog || editingSchedule != null) {
        ScheduleEditorDialog(
            initial = editingSchedule,
            onDismiss = {
                showCreateDialog = false
                editingSchedule = null
            },
            onSave = { title, startH, startM, endH, endM, days, strict, cats ->
                onSaveSchedule(
                    editingSchedule?.id,
                    title,
                    startH,
                    startM,
                    endH,
                    endM,
                    days,
                    strict,
                    editingSchedule?.enabled ?: true,
                    cats
                )
                showCreateDialog = false
                editingSchedule = null
            }
        )
    }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showCreateDialog = true },
                modifier = Modifier.testTag("add_schedule_fab")
            ) {
                Icon(Icons.Default.Add, contentDescription = "Create focus schedule")
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 680.dp)
                    .fillMaxSize()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text("Focus Schedules", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        text = "Evaluated locally and deterministically by Focuss—no cloud latency or AI dependency.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                when (schedulesState) {
                    UiState.Loading -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                    is UiState.Error -> {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                            modifier = Modifier.padding(16.dp)
                        ) {
                            Text(
                                text = schedulesState.message,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                    is UiState.Success -> {
                        val schedules = schedulesState.data
                        val activeNow = remember(schedules) {
                            FocusRuleEvaluator.findActiveSchedule(schedules)
                        }
                        if (schedules.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                                    Column(
                                        modifier = Modifier.padding(24.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Schedule,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(40.dp)
                                        )
                                        Text("No Focus Schedules Configured", style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            text = "Create a recurring morning deep-work or evening wind-down window to automatically block distracting categories.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Button(
                                            onClick = { showCreateDialog = true },
                                            modifier = Modifier.testTag("empty_create_schedule_button")
                                        ) {
                                            Text("Create First Schedule")
                                        }
                                    }
                                }
                            }
                        } else {
                            LazyColumn(
                                contentPadding = PaddingValues(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                if (activeNow != null) {
                                    item {
                                        Surface(
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                text = "Active window right now: ${activeNow.title} (${formatWindow(activeNow)})",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.padding(14.dp)
                                            )
                                        }
                                    }
                                }

                                items(schedules, key = { it.id }) { schedule ->
                                    ScheduleCard(
                                        schedule = schedule,
                                        isActiveNow = activeNow?.id == schedule.id,
                                        onToggle = { enabled -> onToggleSchedule(schedule.id, enabled) },
                                        onEdit = { editingSchedule = schedule },
                                        onDelete = { onDeleteSchedule(schedule.id) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScheduleCard(
    schedule: FocusScheduleEntity,
    isActiveNow: Boolean,
    onToggle: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val dayNames = listOf("M", "T", "W", "T", "F", "S", "S")
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (isActiveNow) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(schedule.title, style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = formatWindow(schedule),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Switch(
                    checked = schedule.enabled,
                    onCheckedChange = onToggle,
                    modifier = Modifier.testTag("schedule_switch_${schedule.id}")
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (1..7).forEach { day ->
                    val active = day in schedule.daysOfWeek
                    Surface(
                        color = if (active) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = dayNames[day - 1],
                            style = MaterialTheme.typography.labelSmall,
                            color = if (active) MaterialTheme.colorScheme.onSecondary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.weight(1f))
                Surface(
                    color = if (schedule.strictMode) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = if (schedule.strictMode) "Strict" else "Flexible",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            if (schedule.targetCategories.isNotEmpty()) {
                Text(
                    text = "Categories: ${schedule.targetCategories.joinToString(", ") { AppCategory.fromRaw(it).displayName }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                IconButton(onClick = onEdit) {
                    Icon(Icons.Default.Edit, contentDescription = "Edit schedule")
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = "Delete schedule")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScheduleEditorDialog(
    initial: FocusScheduleEntity?,
    onDismiss: () -> Unit,
    onSave: (
        title: String,
        startHour: Int,
        startMinute: Int,
        endHour: Int,
        endMinute: Int,
        daysOfWeek: List<Int>,
        strictMode: Boolean,
        targetCategories: List<AppCategory>
    ) -> Unit
) {
    var title by remember { mutableStateOf(initial?.title ?: "Deep Work Window") }
    var startHour by remember { mutableIntStateOf(initial?.startHour ?: 9) }
    var startMinute by remember { mutableIntStateOf(initial?.startMinute ?: 0) }
    var endHour by remember { mutableIntStateOf(initial?.endHour ?: 12) }
    var endMinute by remember { mutableIntStateOf(initial?.endMinute ?: 0) }
    var selectedDays by remember { mutableStateOf(initial?.daysOfWeek ?: listOf(1, 2, 3, 4, 5)) }
    var strictMode by remember { mutableStateOf(initial?.strictMode ?: true) }
    var selectedCategories by remember {
        mutableStateOf(
            initial?.targetCategories?.map { AppCategory.fromRaw(it) }
                ?: listOf(AppCategory.GAMES, AppCategory.SOCIAL)
        )
    }

    val dayLabels = listOf(1 to "Mon", 2 to "Tue", 3 to "Wed", 4 to "Thu", 5 to "Fri", 6 to "Sat", 7 to "Sun")

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "New Focus Schedule" else "Edit Focus Schedule") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(80) },
                    label = { Text("Schedule Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TimeStepperBox(
                        label = "Start",
                        hour = startHour,
                        minute = startMinute,
                        onHourChange = { startHour = it },
                        onMinuteChange = { startMinute = it },
                        modifier = Modifier.weight(1f)
                    )
                    TimeStepperBox(
                        label = "End",
                        hour = endHour,
                        minute = endMinute,
                        onHourChange = { endHour = it },
                        onMinuteChange = { endMinute = it },
                        modifier = Modifier.weight(1f)
                    )
                }

                Text("Active Days", style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    dayLabels.forEach { (dayNum, label) ->
                        val active = dayNum in selectedDays
                        FilterChip(
                            selected = active,
                            onClick = {
                                selectedDays = if (active && selectedDays.size > 1) {
                                    selectedDays - dayNum
                                } else if (!active) {
                                    (selectedDays + dayNum).sorted()
                                } else selectedDays
                            },
                            label = { Text(label) }
                        )
                    }
                }

                Text("Target Categories (in addition to selected apps)", style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AppCategory.entries.forEach { cat ->
                        val active = cat in selectedCategories
                        FilterChip(
                            selected = active,
                            onClick = {
                                selectedCategories = if (active) selectedCategories - cat else selectedCategories + cat
                            },
                            label = { Text(cat.displayName) }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Strict Enforcement", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Apply strict mode during this schedule",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = strictMode, onCheckedChange = { strictMode = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(title, startHour, startMinute, endHour, endMinute, selectedDays, strictMode, selectedCategories)
                },
                modifier = Modifier.testTag("save_schedule_button")
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun TimeStepperBox(
    label: String,
    hour: Int,
    minute: Int,
    onHourChange: (Int) -> Unit,
    onMinuteChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(label, style = MaterialTheme.typography.labelSmall)
            Text(String.format("%02d:%02d", hour, minute), style = MaterialTheme.typography.titleLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedButton(
                    onClick = { onHourChange((hour + 23) % 24) },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                ) { Text("-1h") }
                OutlinedButton(
                    onClick = { onHourChange((hour + 1) % 24) },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                ) { Text("+1h") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedButton(
                    onClick = { onMinuteChange((minute + 45) % 60) },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                ) { Text("-15m") }
                OutlinedButton(
                    onClick = { onMinuteChange((minute + 15) % 60) },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                ) { Text("+15m") }
            }
        }
    }
}

private fun formatWindow(s: FocusScheduleEntity): String =
    String.format("%02d:%02d – %02d:%02d", s.startHour, s.startMinute, s.endHour, s.endMinute)
