package com.pixelassembly.clarity

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pixelassembly.clarity.ui.ClarityViewModel
import com.pixelassembly.clarity.ui.blocking.BlockingScreen
import com.pixelassembly.clarity.ui.home.HomeScreen
import com.pixelassembly.clarity.ui.onboarding.OnboardingScreen
import com.pixelassembly.clarity.ui.protect.ProtectScreen
import com.pixelassembly.clarity.ui.report.ReportScreen
import com.pixelassembly.clarity.ui.theme.ClarityTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }

        setContent {
            ClarityTheme(darkTheme = true) {
                ClarityRootApp()
            }
        }
    }
}

private enum class ClarityTab(val label: String, val icon: ImageVector) {
    HOME("Home", Icons.Rounded.Home),
    BLOCK("Block", Icons.Rounded.Block),
    REPORT("Report", Icons.Rounded.BarChart),
    PROTECT("Protect", Icons.Rounded.Shield)
}

@Composable
private fun ClarityRootApp(viewModel: ClarityViewModel = viewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val lifecycleOwner = LocalLifecycleOwner.current
    var selectedTabIndex by rememberSaveable { mutableIntStateOf(0) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refresh()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(state.feedbackMessage) {
        val msg = state.feedbackMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearFeedback()
        }
    }

    if (!state.settings.onboardingCompleted) {
        OnboardingScreen(
            state = state,
            onSaveDreamNote = viewModel::updateDreamNote,
            onToggleApp = viewModel::toggleAppBlocked,
            onAcceptAccessibilityDisclosure = viewModel::acceptAccessibilityDisclosure,
            onRefreshPermissions = viewModel::refresh,
            onComplete = viewModel::completeOnboarding
        )
    } else {
        val tabs = ClarityTab.entries
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                NavigationBar {
                    tabs.forEachIndexed { idx, tab ->
                        NavigationBarItem(
                            selected = selectedTabIndex == idx,
                            onClick = { selectedTabIndex = idx },
                            icon = {
                                Icon(
                                    imageVector = tab.icon,
                                    contentDescription = tab.label
                                )
                            },
                            label = { Text(tab.label) }
                        )
                    }
                }
            }
        ) { innerPadding ->
            when (tabs[selectedTabIndex]) {
                ClarityTab.HOME -> HomeScreen(
                    state = state,
                    contentPadding = innerPadding,
                    onUpdateDreamNote = viewModel::updateDreamNote,
                    onActivateUrgeShield = viewModel::activateUrgeShield,
                    onEndActiveSession = viewModel::endActiveSessionEarly,
                    onOpenProtectTab = { selectedTabIndex = ClarityTab.PROTECT.ordinal }
                )

                ClarityTab.BLOCK -> BlockingScreen(
                    state = state,
                    contentPadding = innerPadding,
                    onToggleApp = viewModel::toggleAppBlocked,
                    onUpdateMaxOpens = viewModel::updateMaxOpens,
                    onUpdateMaxMinutes = viewModel::updateMaxMinutes,
                    onCancelPendingChange = viewModel::cancelPendingChange,
                    onUpsertSchedule = viewModel::upsertSchedule,
                    onDeleteSchedule = viewModel::deleteSchedule,
                    onAddBlockedDomain = viewModel::addBlockedDomain,
                    onRemoveBlockedDomain = viewModel::removeBlockedDomain
                )

                ClarityTab.REPORT -> ReportScreen(
                    state = state,
                    contentPadding = innerPadding
                )

                ClarityTab.PROTECT -> ProtectScreen(
                    state = state,
                    contentPadding = innerPadding,
                    onToggleAdultFilter = viewModel::toggleAdultFilter,
                    onCancelAdultCoolOff = {
                        viewModel.cancelPendingChange(
                            com.pixelassembly.clarity.data.model.PendingChangeType.ADULT_FILTER_OFF
                        )
                    },
                    onActivateUrgeShield = viewModel::activateUrgeShield,
                    onKindRestart = viewModel::recordKindRestart,
                    onTestBrowsers = viewModel::testSupportedBrowsers,
                    onAcceptAccessibilityDisclosure = viewModel::acceptAccessibilityDisclosure,
                    onRefreshPermissions = viewModel::refresh
                )
            }
        }
    }
}
