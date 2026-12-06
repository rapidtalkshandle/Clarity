package com.pixelassembly.clarity.ui.blocking

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pixelassembly.clarity.data.model.PauseTriggerReason
import com.pixelassembly.clarity.data.model.PendingChangeType
import com.pixelassembly.clarity.data.model.ScheduleBlock
import com.pixelassembly.clarity.data.model.ScheduleType
import com.pixelassembly.clarity.ui.ClarityUiState
import com.pixelassembly.clarity.ui.components.AppIconBadge
import com.pixelassembly.clarity.ui.components.ClarityCard
import com.pixelassembly.clarity.ui.components.StatusChip
import com.pixelassembly.clarity.ui.pause.PauseActivity
import java.text.DateFormat
import java.util.Date

@Composable
fun BlockingScreen(
    state: ClarityUiState,
    contentPadding: PaddingValues,
    onToggleApp: (String, String, Boolean) -> Unit,
    onUpdateMaxOpens: (Int) -> Unit,
    onUpdateMaxMinutes: (Int) -> Unit,
    onCancelPendingChange: (PendingChangeType) -> Unit,
    onUpsertSchedule: (ScheduleBlock) -> Unit,
    onDeleteSchedule: (Long) -> Unit,
    onAddBlockedDomain: (String) -> Unit,
    onRemoveBlockedDomain: (Long) -> Unit
) {
    val context = LocalContext.current
    var selectedTab by remember { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }
    var showAddSchedule by remember { mutableStateOf(false) }
    var newDomainText by remember { mutableStateOf("") }

    val tabs = listOf("Apps", "Limits", "Schedules", "Sites")
    val guardedCount = state.blockedApps.count { it.isBlocked }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = contentPadding.calculateTopPadding())
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Blocking & Control",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
            StatusChip(
                text = "$guardedCount apps",
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.primary
            )
        }

        SecondaryTabRow(selectedTabIndex = selectedTab) {
            tabs.forEachIndexed { idx, title ->
                Tab(
                    selected = selectedTab == idx,
                    onClick = { selectedTab = idx },
                    text = { Text(title) }
                )
            }
        }

        when (selectedTab) {
            // 0: App Blocker with real app icons
            0 -> {
                val filtered = remember(state.blockedApps, searchQuery) {
                    if (searchQuery.isBlank()) {
                        state.blockedApps
                    } else {
                        state.blockedApps.filter {
                            it.appName.contains(searchQuery, ignoreCase = true)
                        }
                    }
                }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 12.dp,
                        bottom = contentPadding.calculateBottomPadding() + 24.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            leadingIcon = {
                                Icon(Icons.Rounded.Search, contentDescription = null)
                            },
                            placeholder = { Text("Search installed apps") },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    items(filtered, key = { it.packageName }) { app ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(MaterialTheme.colorScheme.surface)
                                .border(
                                    1.dp,
                                    if (app.isBlocked) {
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                                    } else {
                                        MaterialTheme.colorScheme.outline
                                    },
                                    RoundedCornerShape(16.dp)
                                )
                                .clickable {
                                    onToggleApp(app.packageName, app.appName, !app.isBlocked)
                                }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AppIconBadge(
                                packageName = app.packageName,
                                appName = app.appName,
                                size = 40.dp
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = app.appName,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = if (app.todayMinutes > 0 || app.todayOpens > 0) {
                                        "${app.todayMinutes}m • ${app.todayOpens} opens today"
                                    } else {
                                        if (app.isBlocked) "Pause guard active" else "Not guarded"
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (app.isBlocked) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    maxLines = 1
                                )
                            }
                            if (app.isBlocked) {
                                IconButton(
                                    onClick = {
                                        context.startActivity(
                                            PauseActivity.createIntent(
                                                context = context,
                                                packageName = app.packageName,
                                                appName = app.appName,
                                                triggerReason = PauseTriggerReason.APP_PAUSE,
                                                blockedDomain = null,
                                                isPreview = true
                                            )
                                        )
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.PauseCircle,
                                        contentDescription = "Preview pause",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            Checkbox(
                                checked = app.isBlocked,
                                onCheckedChange = { checked ->
                                    onToggleApp(app.packageName, app.appName, checked)
                                }
                            )
                        }
                    }
                }
            }

            // 1: Daily Limits with 24h cool-off for loosening
            1 -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 12.dp,
                        bottom = contentPadding.calculateBottomPadding() + 24.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        ClarityCard(accentGlow = true) {
                            Text(
                                text = "SMARTER ALLOWANCE RULES",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Stricter limits apply immediately. Looser limits take 24 hours so weak moments can't undo your goals.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    item {
                        LimitStepperCard(
                            title = "Daily opens per app",
                            subtitle = "After this many opens, the Continue button disappears.",
                            valueLabel = "${state.settings.maxOpensPerDay} opens/day",
                            onDecrease = {
                                onUpdateMaxOpens((state.settings.maxOpensPerDay - 1).coerceAtLeast(1))
                            },
                            onIncrease = {
                                onUpdateMaxOpens((state.settings.maxOpensPerDay + 1).coerceAtMost(30))
                            }
                        )
                    }

                    item {
                        LimitStepperCard(
                            title = "Daily minutes per app",
                            subtitle = "Total daily time budget before entry locks until tomorrow.",
                            valueLabel = "${state.settings.maxMinutesPerDay} min/day",
                            onDecrease = {
                                onUpdateMaxMinutes((state.settings.maxMinutesPerDay - 5).coerceAtLeast(5))
                            },
                            onIncrease = {
                                onUpdateMaxMinutes((state.settings.maxMinutesPerDay + 5).coerceAtMost(240))
                            }
                        )
                    }

                    if (state.pendingCoolOffs.isNotEmpty()) {
                        item {
                            ClarityCard(highlightBorder = true) {
                                Text(
                                    text = "PENDING 24-HOUR COOL-OFF",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.tertiary
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                state.pendingCoolOffs.forEach { pending ->
                                    val timeStr = DateFormat.getDateTimeInstance(
                                        DateFormat.SHORT,
                                        DateFormat.SHORT
                                    ).format(Date(pending.effectiveAtMillis))
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = pending.label,
                                                style = MaterialTheme.typography.titleMedium
                                            )
                                            Text(
                                                text = "${pending.targetDescription} • Takes effect $timeStr",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        TextButton(
                                            onClick = { onCancelPendingChange(pending.type) }
                                        ) {
                                            Text("Cancel")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 2: Schedules (Study, Work, Sleep)
            2 -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 12.dp,
                        bottom = contentPadding.calculateBottomPadding() + 24.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        Button(
                            onClick = { showAddSchedule = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Add Study / Work / Sleep schedule")
                        }
                    }

                    items(state.schedules, key = { it.id }) { schedule ->
                        ClarityCard(highlightBorder = schedule.isEnabled) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Schedule,
                                    contentDescription = null,
                                    tint = if (schedule.isEnabled) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = schedule.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        StatusChip(
                                            text = schedule.type.displayName,
                                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "${schedule.formattedWindow()} • Strict block",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = schedule.isEnabled,
                                    onCheckedChange = { enabled ->
                                        onUpsertSchedule(schedule.copy(isEnabled = enabled))
                                    }
                                )
                                IconButton(onClick = { onDeleteSchedule(schedule.id) }) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "Delete schedule"
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 3: Custom Blocked Websites
            3 -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .imePadding(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 12.dp,
                        bottom = contentPadding.calculateBottomPadding() + 24.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        ClarityCard {
                            Text(
                                text = "Add website to block",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = newDomainText,
                                    onValueChange = { newDomainText = it },
                                    placeholder = { Text("e.g. reddit.com") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.weight(1f)
                                )
                                Button(
                                    onClick = {
                                        onAddBlockedDomain(newDomainText)
                                        newDomainText = ""
                                    },
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Text("Block")
                                }
                            }
                        }
                    }

                    items(state.blockedDomains, key = { it.id }) { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(MaterialTheme.colorScheme.surface)
                                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = item.domain,
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { onRemoveBlockedDomain(item.id) }) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Remove site"
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddSchedule) {
        AddScheduleDialog(
            onDismiss = { showAddSchedule = false },
            onSave = { block ->
                onUpsertSchedule(block)
                showAddSchedule = false
            }
        )
    }
}

@Composable
private fun LimitStepperCard(
    title: String,
    subtitle: String,
    valueLabel: String,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit
) {
    ClarityCard {
        Text(text = title, style = MaterialTheme.typography.titleMedium)
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            OutlinedButton(onClick = onDecrease, shape = RoundedCornerShape(12.dp)) {
                Text("Stricter (-)")
            }
            Text(
                text = valueLabel,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            OutlinedButton(onClick = onIncrease, shape = RoundedCornerShape(12.dp)) {
                Text("Looser (+)")
            }
        }
    }
}

@Composable
private fun AddScheduleDialog(
    onDismiss: () -> Unit,
    onSave: (ScheduleBlock) -> Unit
) {
    var name by remember { mutableStateOf("Study Focus") }
    var type by remember { mutableStateOf(ScheduleType.STUDY) }
    var startHour by remember { mutableIntStateOf(18) }
    var endHour by remember { mutableIntStateOf(20) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Schedule Block") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Label") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(ScheduleType.STUDY, ScheduleType.WORK, ScheduleType.SLEEP).forEach { t ->
                        FilterChip(
                            selected = type == t,
                            onClick = { type = t },
                            label = { Text(t.displayName) }
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Start: ${ScheduleBlock.formatMinutes(startHour * 60)}")
                    Row {
                        TextButton(onClick = { startHour = (startHour + 23) % 24 }) { Text("-1h") }
                        TextButton(onClick = { startHour = (startHour + 1) % 24 }) { Text("+1h") }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("End: ${ScheduleBlock.formatMinutes(endHour * 60)}")
                    Row {
                        TextButton(onClick = { endHour = (endHour + 23) % 24 }) { Text("-1h") }
                        TextButton(onClick = { endHour = (endHour + 1) % 24 }) { Text("+1h") }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        ScheduleBlock(
                            name = name.trim().ifEmpty { type.displayName },
                            type = type,
                            startMinuteOfDay = startHour * 60,
                            endMinuteOfDay = endHour * 60,
                            isEnabled = true,
                            isStrict = true
                        )
                    )
                }
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
