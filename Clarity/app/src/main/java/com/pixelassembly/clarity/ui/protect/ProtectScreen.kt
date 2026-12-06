package com.pixelassembly.clarity.ui.protect

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pixelassembly.clarity.data.local.AdultDomainBlocklist
import com.pixelassembly.clarity.data.model.PendingChangeType
import com.pixelassembly.clarity.ui.ClarityUiState
import com.pixelassembly.clarity.ui.components.ClarityCard
import com.pixelassembly.clarity.ui.pause.BreathingGuideBox
import java.text.DateFormat
import java.util.Date

@Composable
fun ProtectScreen(
    state: ClarityUiState,
    contentPadding: PaddingValues,
    onToggleAdultFilter: (Boolean) -> Unit,
    onCancelAdultCoolOff: () -> Unit,
    onActivateUrgeShield: () -> Unit,
    onKindRestart: () -> Unit,
    onTestBrowsers: () -> Unit,
    onAcceptAccessibilityDisclosure: () -> Unit,
    onRefreshPermissions: () -> Unit
) {
    val context = LocalContext.current
    val status = state.protectionStatus
    var showKindRestartDialog by remember { mutableStateOf(false) }
    var showDisclosureDialog by remember { mutableStateOf(false) }

    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        onRefreshPermissions()
    }

    val adultCoolOff = state.pendingCoolOffs.firstOrNull {
        it.type == PendingChangeType.ADULT_FILTER_OFF
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = contentPadding.calculateTopPadding() + 12.dp,
            bottom = contentPadding.calculateBottomPadding() + 20.dp
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text(
                text = "Adult Content Protection",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
        }

        // Urge Button (V1)
        item {
            ClarityCard(highlightBorder = status.urgeShieldActive) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Shield,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Urge Button (15-min shield)",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Immediately locks chosen apps and all supported browsers for 15 minutes while showing your dream note and a calm breathing guide.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(12.dp))
                if (status.urgeShieldActive) {
                    Text(
                        text = "Active • ${status.urgeShieldRemainingSeconds / 60 + 1} minute(s) remaining",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    BreathingGuideBox()
                } else {
                    Button(
                        onClick = onActivateUrgeShield,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer
                        )
                    ) {
                        Text("Activate 15-min Urge Shield", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // Adult Site Filter + 24h Cool-off to disable
        item {
            ClarityCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Adult site filter",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "${AdultDomainBlocklist.maintainedAdultDomains.size} maintained domains + ${state.blockedDomains.size} custom sites. Disabling takes 24 hours.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = state.settings.adultFilterEnabled,
                        onCheckedChange = onToggleAdultFilter
                    )
                }

                if (adultCoolOff != null) {
                    val timeStr = DateFormat.getDateTimeInstance(
                        DateFormat.SHORT,
                        DateFormat.SHORT
                    ).format(Date(adultCoolOff.effectiveAtMillis))
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.tertiaryContainer)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Turns off $timeStr",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onCancelAdultCoolOff) {
                            Text("Keep on")
                        }
                    }
                }
            }
        }

        // Browser Verification & Status
        item {
            ClarityCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Public,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Supported Browsers",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(
                        onClick = onTestBrowsers,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Test browsers")
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = status.summaryLine,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (status.accessibilityEnabled) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.tertiary
                    }
                )
                Spacer(modifier = Modifier.height(8.dp))
                val installed = state.browserChecks.filter { it.isInstalled }
                if (installed.isEmpty()) {
                    Text(
                        text = "No supported browsers detected on this device.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        installed.forEach { b ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = if (status.accessibilityEnabled) {
                                        Icons.Rounded.CheckCircle
                                    } else {
                                        Icons.Rounded.WarningAmber
                                    },
                                    contentDescription = null,
                                    tint = if (status.accessibilityEnabled) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.tertiary
                                    },
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "${b.displayName} — ${if (status.accessibilityEnabled) "URL guard active" else "Needs Accessibility guard"}",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                    }
                }
            }
        }

        // Kind Restart (V1)
        item {
            ClarityCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Favorite,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Kind restart",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Had a slip? Reset calmly without shame. Clarity keeps your clean streak (${state.settings.streakDays} days) and time won back.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = { showKindRestartDialog = true },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Log a kind restart")
                }
            }
        }

        // Permissions & Policy Controls
        item {
            ClarityCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.VerifiedUser,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Device Permissions",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))

                PermissionRow(
                    title = "Accessibility Guard",
                    granted = status.accessibilityEnabled,
                    actionLabel = "Enable",
                    onAction = { showDisclosureDialog = true }
                )
                Spacer(modifier = Modifier.height(8.dp))
                PermissionRow(
                    title = "Usage Access",
                    granted = status.usageAccessEnabled,
                    actionLabel = "Grant",
                    onAction = {
                        context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                    }
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    Spacer(modifier = Modifier.height(8.dp))
                    PermissionRow(
                        title = "1-Minute Warning Notifications",
                        granted = status.notificationsEnabled,
                        actionLabel = "Allow",
                        onAction = {
                            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    )
                }
            }
        }
    }

    if (showKindRestartDialog) {
        AlertDialog(
            onDismissRequest = { showKindRestartDialog = false },
            title = { Text("You're still moving forward") },
            text = {
                Text(
                    "Slips are part of building a new habit, never a reason for shame. Your ${state.settings.streakDays}-day streak and time won back are preserved.\n\n" +
                        "Note: Blockers support habit change, and if you ever feel unable to stop, talking with a counsellor or a trusted adult can make a real difference."
                )
            },
            confirmButton = {
                Button(onClick = {
                    onKindRestart()
                    showKindRestartDialog = false
                }) {
                    Text("Continue with kindness")
                }
            },
            dismissButton = {
                TextButton(onClick = { showKindRestartDialog = false }) {
                    Text("Close")
                }
            }
        )
    }

    if (showDisclosureDialog) {
        AlertDialog(
            onDismissRequest = { showDisclosureDialog = false },
            icon = {
                Icon(Icons.Rounded.AccessibilityNew, contentDescription = null)
            },
            title = { Text("Accessibility Service Disclosure") },
            text = {
                Text(
                    "Clarity uses Android's AccessibilityService strictly on your device to:\n\n" +
                        "1. Detect when a guarded app opens so your Pause screen appears.\n" +
                        "2. Check the address bar of supported browsers for blocked or adult domains.\n\n" +
                        "Clarity never reads messages, passwords, or keystrokes, and never sends data off your phone."
                )
            },
            confirmButton = {
                Button(onClick = {
                    onAcceptAccessibilityDisclosure()
                    showDisclosureDialog = false
                    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                }) {
                    Text("I agree & open settings")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDisclosureDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun PermissionRow(
    title: String,
    granted: Boolean,
    actionLabel: String,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (granted) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
            contentDescription = null,
            tint = if (granted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f)
        )
        if (granted) {
            Text(
                text = "Active",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
        } else {
            OutlinedButton(
                onClick = onAction,
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(actionLabel)
            }
        }
    }
}
