package com.pixelassembly.clarity.ui.pause

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.pixelassembly.clarity.ClarityApplication
import com.pixelassembly.clarity.data.PauseEvaluation
import com.pixelassembly.clarity.data.model.ClaritySettings
import com.pixelassembly.clarity.data.model.PauseTriggerReason
import com.pixelassembly.clarity.service.ClaritySessionService
import com.pixelassembly.clarity.ui.components.AppIconBadge
import com.pixelassembly.clarity.ui.theme.CalmTeal
import com.pixelassembly.clarity.ui.theme.CalmTealContainer
import com.pixelassembly.clarity.ui.theme.ClarityTheme
import com.pixelassembly.clarity.ui.theme.ObsidianBg
import com.pixelassembly.clarity.ui.theme.SlateBorder
import com.pixelassembly.clarity.ui.theme.SlateElevated
import com.pixelassembly.clarity.ui.theme.SlateSurface
import com.pixelassembly.clarity.ui.theme.SoftRose
import com.pixelassembly.clarity.ui.theme.TextPrimary
import com.pixelassembly.clarity.ui.theme.TextSecondary
import com.pixelassembly.clarity.ui.theme.WarmAmber
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

class PauseActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )

        val pkg = intent.getStringExtra(EXTRA_PACKAGE_NAME) ?: packageName
        val appName = intent.getStringExtra(EXTRA_APP_NAME) ?: "App"
        val reasonName = intent.getStringExtra(EXTRA_TRIGGER_REASON)
        val triggerReason = runCatching {
            PauseTriggerReason.valueOf(reasonName ?: PauseTriggerReason.APP_PAUSE.name)
        }.getOrDefault(PauseTriggerReason.APP_PAUSE)
        val blockedDomain = intent.getStringExtra(EXTRA_BLOCKED_DOMAIN)
        val isPreview = intent.getBooleanExtra(EXTRA_IS_PREVIEW, false)

        val repo = (applicationContext as ClarityApplication).repository

        setContent {
            ClarityTheme(darkTheme = true) {
                var evaluation by remember { mutableStateOf<PauseEvaluation?>(null) }
                var settings by remember { mutableStateOf(ClaritySettings()) }

                LaunchedEffect(pkg, triggerReason) {
                    settings = repo.preferences.getSettingsSnapshot()
                    evaluation = repo.evaluateAppOpen(pkg).copy(
                        triggerReason = triggerReason
                    )
                }

                BackHandler {
                    closeAndReturnHome(
                        isPreview = isPreview,
                        pkg = pkg,
                        appName = appName,
                        recordClose = false
                    )
                }

                val currentEval = evaluation
                if (currentEval != null) {
                    PauseScreenContent(
                        packageName = pkg,
                        appName = appName,
                        dreamNote = settings.dreamNote,
                        evaluation = currentEval,
                        blockedDomain = blockedDomain,
                        urgeShieldUntilMillis = settings.urgeShieldUntilMillis,
                        onCloseApp = {
                            closeAndReturnHome(
                                isPreview = isPreview,
                                pkg = pkg,
                                appName = appName,
                                recordClose = true
                            )
                        },
                        onUnlockWithSession = { reasonText, minutes, isEmergency ->
                            lifecycleScope.launch {
                                val session = repo.grantSession(
                                    packageName = pkg,
                                    appName = appName,
                                    reason = reasonText,
                                    durationMinutes = minutes,
                                    isEmergency = isEmergency
                                )
                                ClaritySessionService.startSessionTimer(
                                    context = this@PauseActivity,
                                    packageName = pkg,
                                    appName = appName,
                                    expiresAtMillis = session.expiresAtMillis
                                )
                                finish()
                            }
                        }
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(ObsidianBg)
                    )
                }
            }
        }
    }

    private fun closeAndReturnHome(
        isPreview: Boolean,
        pkg: String,
        appName: String,
        recordClose: Boolean
    ) {
        val repo = (applicationContext as ClarityApplication).repository
        if (recordClose) {
            lifecycleScope.launch {
                repo.recordClosedOnPause(pkg, appName)
            }
        }
        if (isPreview) {
            finish()
        } else {
            val homeIntent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_HOME)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            startActivity(homeIntent)
            finish()
        }
    }

    companion object {
        private const val EXTRA_PACKAGE_NAME = "extra_package_name"
        private const val EXTRA_APP_NAME = "extra_app_name"
        private const val EXTRA_TRIGGER_REASON = "extra_trigger_reason"
        private const val EXTRA_BLOCKED_DOMAIN = "extra_blocked_domain"
        private const val EXTRA_IS_PREVIEW = "extra_is_preview"

        fun createIntent(
            context: Context,
            packageName: String,
            appName: String,
            triggerReason: PauseTriggerReason,
            blockedDomain: String?,
            isPreview: Boolean = false
        ): Intent = Intent(context, PauseActivity::class.java).apply {
            putExtra(EXTRA_PACKAGE_NAME, packageName)
            putExtra(EXTRA_APP_NAME, appName)
            putExtra(EXTRA_TRIGGER_REASON, triggerReason.name)
            putExtra(EXTRA_BLOCKED_DOMAIN, blockedDomain)
            putExtra(EXTRA_IS_PREVIEW, isPreview)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PauseScreenContent(
    packageName: String,
    appName: String,
    dreamNote: String,
    evaluation: PauseEvaluation,
    blockedDomain: String?,
    urgeShieldUntilMillis: Long,
    onCloseApp: () -> Unit,
    onUnlockWithSession: (reason: String, durationMinutes: Int, isEmergency: Boolean) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    var holdCompleted by remember { mutableStateOf(false) }
    var selectedReason by remember { mutableStateOf("Reply to someone") }
    var selectedMinutes by remember { mutableIntStateOf(5) }
    var selectedAlternative by remember { mutableStateOf<String?>(null) }
    var isHolding by remember { mutableStateOf(false) }
    var holdProgress by remember { mutableFloatStateOf(0f) }
    val coroutineScope = rememberCoroutineScope()

    val isHardBlock = (evaluation.triggerReason == PauseTriggerReason.WEBSITE_BLOCK) ||
        (evaluation.triggerReason == PauseTriggerReason.URGE_SHIELD) ||
        (evaluation.triggerReason == PauseTriggerReason.SCHEDULE_BLOCK) ||
        evaluation.allowanceExhausted

    val holdTotalMs = (evaluation.holdSeconds.coerceAtLeast(1) * 1000L)

    val animatedProgress by animateFloatAsState(
        targetValue = holdProgress,
        animationSpec = tween(durationMillis = 80),
        label = "holdProgress"
    )

    val reasons = listOf(
        "Reply to someone",
        "Check something specific",
        "Intentional break",
        "Just bored"
    )

    val remainingAllowanceMinutes = (evaluation.maxMinutesPerDay - evaluation.minutesToday)
        .coerceAtLeast(1)
    val timerOptions = listOf(5, 10, 15).map { opt ->
        opt to opt.coerceAtMost(remainingAllowanceMinutes)
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = ObsidianBg
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            CalmTeal.copy(alpha = 0.08f),
                            ObsidianBg
                        ),
                        radius = 900f
                    )
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .safeDrawingPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Top target app & context pill
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(100.dp))
                        .background(SlateSurface)
                        .border(1.dp, SlateBorder, RoundedCornerShape(100.dp))
                        .padding(start = 8.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AppIconBadge(
                        packageName = packageName,
                        appName = appName,
                        size = 24.dp
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(
                        imageVector = when (evaluation.triggerReason) {
                            PauseTriggerReason.URGE_SHIELD -> Icons.Rounded.Shield
                            else -> Icons.Rounded.Lock
                        },
                        contentDescription = null,
                        tint = if (isHardBlock) WarmAmber else CalmTeal,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = when (evaluation.triggerReason) {
                            PauseTriggerReason.URGE_SHIELD -> {
                                val mins = ((urgeShieldUntilMillis - System.currentTimeMillis()) / 60_000L)
                                    .toInt()
                                    .coerceAtLeast(1)
                                "Urge Shield • ${mins}m left"
                            }
                            PauseTriggerReason.WEBSITE_BLOCK ->
                                "Blocked • ${blockedDomain ?: "Protected filter"}"
                            PauseTriggerReason.SCHEDULE_BLOCK ->
                                "${evaluation.activeScheduleName ?: "Focus"} schedule"
                            PauseTriggerReason.ALLOWANCE_EXHAUSTED ->
                                "Allowance reached (${evaluation.opensToday}/${evaluation.maxOpensPerDay})"
                            PauseTriggerReason.APP_PAUSE ->
                                "$appName • Open ${evaluation.opensToday + 1} of ${evaluation.maxOpensPerDay}"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary
                    )
                }

                Spacer(modifier = Modifier.height(22.dp))

                // Dream note is the BIGGEST text on the pause screen
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "REMEMBER YOUR DREAM",
                        style = MaterialTheme.typography.labelMedium,
                        color = CalmTeal,
                        letterSpacing = 1.8.sp
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = "“$dreamNote”",
                        style = MaterialTheme.typography.displaySmall.copy(
                            fontSize = 30.sp,
                            lineHeight = 40.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = TextPrimary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = when (evaluation.triggerReason) {
                            PauseTriggerReason.ALLOWANCE_EXHAUSTED ->
                                "Today's allowance (${evaluation.opensToday}/${evaluation.maxOpensPerDay} opens, ${evaluation.minutesToday}/${evaluation.maxMinutesPerDay} min) is used. Entry reopens tomorrow."
                            PauseTriggerReason.URGE_SHIELD ->
                                "Breathe through the wave. Distracting apps and browsers stay paused for 15 minutes."
                            PauseTriggerReason.WEBSITE_BLOCK ->
                                "Clarity kept this site closed to protect your focus and peace of mind."
                            else ->
                                "Used today: ${evaluation.minutesToday}m / ${evaluation.maxMinutesPerDay}m • Pause wait: ${evaluation.holdSeconds}s"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (evaluation.triggerReason == PauseTriggerReason.ALLOWANCE_EXHAUSTED) {
                            WarmAmber
                        } else {
                            TextSecondary
                        },
                        textAlign = TextAlign.Center
                    )
                }

                Spacer(modifier = Modifier.height(22.dp))

                // Do this instead (V1) OR Reason & Timer after hold completes
                if (!holdCompleted) {
                    DoThisInsteadSection(
                        selectedAlternative = selectedAlternative,
                        onSelectAlternative = { id ->
                            selectedAlternative = if (selectedAlternative == id) null else id
                        },
                        onCommitToAlternative = onCloseApp
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(22.dp))
                            .background(SlateSurface)
                            .border(1.dp, SlateBorder, RoundedCornerShape(22.dp))
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Why are you opening $appName?",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            reasons.forEach { r ->
                                FilterChip(
                                    selected = selectedReason == r,
                                    onClick = { selectedReason = r },
                                    label = { Text(r) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = CalmTealContainer,
                                        selectedLabelColor = CalmTeal
                                    )
                                )
                            }
                        }

                        Text(
                            text = "How long do you need?",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            listOf(5, 10, 15).forEach { mins ->
                                val effectiveMins = timerOptions.first { it.first == mins }.second
                                val selected = selectedMinutes == mins
                                OutlinedButton(
                                    onClick = { selectedMinutes = mins },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = if (selected) CalmTealContainer else SlateElevated,
                                        contentColor = if (selected) CalmTeal else TextPrimary
                                    )
                                ) {
                                    Text(
                                        text = if (effectiveMins < mins) "${effectiveMins}m" else "${mins}m",
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }

                        Button(
                            onClick = {
                                val chosen = selectedMinutes.coerceAtMost(remainingAllowanceMinutes)
                                onUnlockWithSession(selectedReason, chosen, false)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CalmTeal,
                                contentColor = Color(0xFF042F2E)
                            )
                        ) {
                            Text(
                                text = "Open $appName for ${selectedMinutes.coerceAtMost(remainingAllowanceMinutes)} min",
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(22.dp))

                // Bottom Actions: Close app is LARGE; Continue is SMALL (and disappears when allowance exhausted / hard block)
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Button(
                        onClick = onCloseApp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(60.dp),
                        shape = RoundedCornerShape(18.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CalmTeal,
                            contentColor = Color(0xFF042F2E)
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = null,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Close app",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            )
                        )
                    }

                    // Continue button disappears completely when allowance exhausted or hard-blocked
                    AnimatedVisibility(visible = !isHardBlock && !holdCompleted) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(SlateSurface)
                                .border(
                                    width = 1.dp,
                                    color = if (isHolding) CalmTeal else SlateBorder,
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .pointerInput(holdTotalMs) {
                                    awaitEachGesture {
                                        awaitFirstDown(requireUnconsumed = false)
                                        isHolding = true
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        val start = System.currentTimeMillis()
                                        val job = coroutineScope.launch {
                                            while (isActive) {
                                                val elapsed = System.currentTimeMillis() - start
                                                val fraction = (elapsed.toFloat() / holdTotalMs.toFloat())
                                                    .coerceIn(0f, 1f)
                                                holdProgress = fraction
                                                if (fraction >= 1f) {
                                                    holdCompleted = true
                                                    isHolding = false
                                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    break
                                                }
                                                delay(30.milliseconds)
                                            }
                                        }
                                        waitForUpOrCancellation()
                                        job.cancel()
                                        if (!holdCompleted) {
                                            isHolding = false
                                            holdProgress = 0f
                                        }
                                    }
                                }
                                .padding(horizontal = 18.dp, vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (isHolding || animatedProgress > 0f) {
                                    CircularProgressIndicator(
                                        progress = { animatedProgress },
                                        modifier = Modifier.size(16.dp),
                                        color = CalmTeal,
                                        trackColor = SlateElevated,
                                        strokeWidth = 2.dp
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                }
                                Text(
                                    text = if (isHolding) {
                                        val left = ((1f - animatedProgress) * evaluation.holdSeconds)
                                            .toInt()
                                            .coerceAtLeast(1)
                                        "Keep holding… ${left}s"
                                    } else {
                                        "Hold ${evaluation.holdSeconds}s to continue"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (isHolding) CalmTeal else TextSecondary
                                )
                            }
                            if (isHolding || animatedProgress > 0f) {
                                LinearProgressIndicator(
                                    progress = { animatedProgress },
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .width(140.dp)
                                        .height(2.dp),
                                    color = CalmTeal,
                                    trackColor = Color.Transparent,
                                    strokeCap = StrokeCap.Round
                                )
                            }
                        }
                    }

                    // Emergency access (calls always work + limited emergency unlocks)
                    if (isHardBlock &&
                        evaluation.triggerReason != PauseTriggerReason.URGE_SHIELD &&
                        evaluation.triggerReason != PauseTriggerReason.WEBSITE_BLOCK
                    ) {
                        if (evaluation.emergencyUnlocksRemaining > 0) {
                            TextButton(
                                onClick = {
                                    onUnlockWithSession("Emergency unlock", 3, true)
                                }
                            ) {
                                Text(
                                    text = "Emergency 3-min unlock (${evaluation.emergencyUnlocksRemaining} left today)",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = SoftRose
                                )
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Phone,
                            contentDescription = null,
                            tint = TextSecondary,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Phone calls & emergency contacts always work.",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DoThisInsteadSection(
    selectedAlternative: String?,
    onSelectAlternative: (String) -> Unit,
    onCommitToAlternative: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(SlateSurface)
            .border(1.dp, SlateBorder, RoundedCornerShape(22.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "Do this instead",
            style = MaterialTheme.typography.titleMedium,
            color = TextPrimary
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AlternativeChip(
                icon = Icons.AutoMirrored.Rounded.DirectionsWalk,
                label = "5-min walk",
                highlighted = selectedAlternative == "walk",
                modifier = Modifier.weight(1f),
                onClick = { onSelectAlternative("walk") }
            )
            AlternativeChip(
                icon = Icons.Rounded.AutoStories,
                label = "1 book page",
                highlighted = selectedAlternative == "book",
                modifier = Modifier.weight(1f),
                onClick = { onSelectAlternative("book") }
            )
            AlternativeChip(
                icon = Icons.Rounded.Air,
                label = "1 breath",
                highlighted = selectedAlternative == "breath",
                modifier = Modifier.weight(1f),
                onClick = { onSelectAlternative("breath") }
            )
        }

        AnimatedVisibility(visible = selectedAlternative == "breath") {
            BreathingGuideBox()
        }

        AnimatedVisibility(visible = selectedAlternative == "walk" || selectedAlternative == "book") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (selectedAlternative == "walk") {
                        "Step away from the screen for 5 minutes and let your mind reset."
                    } else {
                        "Read just one page of a book instead of scrolling."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
                OutlinedButton(
                    onClick = onCommitToAlternative,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("I'll do this instead", color = CalmTeal)
                }
            }
        }
    }
}

@Composable
private fun AlternativeChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    highlighted: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (highlighted) CalmTealContainer else SlateElevated)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = CalmTeal,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (highlighted) CalmTeal else TextPrimary,
            maxLines = 1
        )
    }
}

@Composable
fun BreathingGuideBox(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "breathing")
    val scale by transition.animateFloat(
        initialValue = 0.72f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "breathScale"
    )
    val phaseText = if (scale > 0.89f) "Inhale slowly…" else "Exhale gently…"

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(92.dp)
                .scale(scale)
                .clip(CircleShape)
                .background(CalmTealContainer)
                .border(2.dp, CalmTeal, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Breathe",
                style = MaterialTheme.typography.labelMedium,
                color = CalmTeal
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = phaseText,
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary
        )
    }
}
