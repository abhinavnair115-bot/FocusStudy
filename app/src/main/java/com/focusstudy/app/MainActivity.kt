package com.focusstudy.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import com.focusstudy.app.ui.NavTab
import com.focusstudy.app.ui.StudyViewModel
import com.focusstudy.app.ui.components.SettingsDialog
import com.focusstudy.app.ui.screens.AiSearchScreen
import com.focusstudy.app.ui.screens.BlockerScreen
import com.focusstudy.app.ui.screens.PlannerScreen
import com.focusstudy.app.ui.screens.TodayScreen
import com.focusstudy.app.ui.theme.FocusStudyTheme
import java.time.LocalDate

class MainActivity : ComponentActivity() {

    private val viewModel: StudyViewModel by viewModels()

    private val notifPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* optional notification permission */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Defend against tapjacking / malicious overlay click-stealing attacks
        window.decorView.filterTouchesWhenObscured = true

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        setContent {
            FocusStudyTheme {
                FocusStudyRoot(viewModel = viewModel)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshSystemPermissionsAndUsage()
    }
}

@Composable
private fun FocusStudyRoot(viewModel: StudyViewModel) {
    val state by viewModel.uiState.collectAsState()
    val focusState by viewModel.focusState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    var showSettings by remember { mutableStateOf(false) }

    LaunchedEffect(state.snackbarMessage) {
        state.snackbarMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    val todayTopics = remember(state.topics, state.subjects, state.chapters) {
        viewModel.getTopicsWithContextForDate(LocalDate.now())
    }
    val selectedDateTopics = remember(state.topics, state.subjects, state.chapters, state.selectedDate) {
        viewModel.getTopicsWithContextForDate(state.selectedDate)
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            NavigationBar {
                NavTab.entries.forEach { tab ->
                    val icon = when (tab) {
                        NavTab.TODAY -> Icons.Rounded.Dashboard
                        NavTab.PLANNER -> Icons.Rounded.CalendarMonth
                        NavTab.AI_SEARCH -> Icons.Rounded.AutoAwesome
                        NavTab.BLOCKER -> Icons.Rounded.Shield
                    }
                    NavigationBarItem(
                        selected = state.activeTab == tab,
                        onClick = { viewModel.selectTab(tab) },
                        icon = { Icon(icon, contentDescription = tab.label) },
                        label = { Text(tab.label) }
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (state.activeTab) {
                NavTab.TODAY -> TodayScreen(
                    state = state,
                    todayTopics = todayTopics,
                    onOpenSettings = { showSettings = true },
                    onToggleTopic = { viewModel.toggleTopicCompleted(it.topic) },
                    onStartFocus = { viewModel.startFocusForTopic(it.topic) },
                    onAskAi = { viewModel.askAiFromTopic(it) },
                    onOpenPlanner = { viewModel.selectTab(NavTab.PLANNER) }
                )

                NavTab.PLANNER -> PlannerScreen(
                    state = state,
                    selectedDateTopics = selectedDateTopics,
                    onSelectDate = { viewModel.selectDate(it) },
                    onRebalance = { viewModel.rebalanceSchedule() },
                    onAddSubject = { name, date, color -> viewModel.addSubject(name, date, color) },
                    onUpdateSubjectDate = { id, date -> viewModel.updateSubjectTargetDate(id, date) },
                    onDeleteSubject = { viewModel.deleteSubject(it) },
                    onAddChapter = { subjId, title -> viewModel.addChapter(subjId, title) },
                    onDeleteChapter = { viewModel.deleteChapter(it) },
                    onAddTopic = { sId, cId, title, mins, diff -> viewModel.addTopic(sId, cId, title, mins, diff) },
                    onToggleTopic = { viewModel.toggleTopicCompleted(it) },
                    onDeleteTopic = { viewModel.deleteTopic(it) },
                    onStartFocus = { viewModel.startFocusForTopic(it.topic) },
                    onAskAi = { viewModel.askAiFromTopic(it) }
                )

                NavTab.AI_SEARCH -> AiSearchScreen(
                    state = state,
                    onSelectMode = { viewModel.setAiMode(it) },
                    onToggleWebGrounding = { viewModel.setAiWebGrounding(it) },
                    onClearTopicContext = { viewModel.setAiTopicContext(null) },
                    onSendQuery = { q, cont -> viewModel.sendAiQuery(q, cont) },
                    onClearHistory = { viewModel.clearAiHistory() },
                    onOpenSettings = { showSettings = true }
                )

                NavTab.BLOCKER -> BlockerScreen(
                    state = state,
                    focusState = focusState,
                    onToggleAppFocusBlock = { pkg, name, enabled -> viewModel.toggleAppFocusBlock(pkg, name, enabled) },
                    onUpdateAppDailyLimit = { pkg, name, mins -> viewModel.updateAppDailyLimit(pkg, name, mins) },
                    onToggleLimitBlocking = { viewModel.setAppLimitBlockingEnabled(it) },
                    onToggleEmergencyUnlock = { viewModel.setEmergencyUnlockAllowed(it) }
                )
            }
        }
    }

    if (showSettings) {
        SettingsDialog(
            hasApiKey = state.apiKeyConfigured,
            initialScreenTimeGoal = state.dailyScreenTimeGoalMinutes,
            initialStudyGoal = state.dailyStudyGoalMinutes,
            onDismiss = { showSettings = false },
            onClearApiKey = {
                viewModel.clearGeminiApiKey()
                showSettings = false
            },
            onSave = { key, screenGoal, studyGoal ->
                viewModel.saveSettings(key, screenGoal, studyGoal)
                showSettings = false
            }
        )
    }
}
