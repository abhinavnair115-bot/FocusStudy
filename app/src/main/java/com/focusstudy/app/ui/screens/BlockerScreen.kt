package com.focusstudy.app.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.focusstudy.app.data.BlockedAppRule
import com.focusstudy.app.data.FocusSessionState
import com.focusstudy.app.service.FocusSessionManager
import com.focusstudy.app.ui.MainUiState
import com.focusstudy.app.ui.theme.AmberAccent
import com.focusstudy.app.ui.theme.EmeraldSuccess
import com.focusstudy.app.ui.theme.RoseError

@Composable
fun BlockerScreen(
    state: MainUiState,
    focusState: FocusSessionState,
    onToggleAppFocusBlock: (String, String, Boolean) -> Unit,
    onUpdateAppDailyLimit: (String, String, Int) -> Unit,
    onToggleLimitBlocking: (Boolean) -> Unit,
    onToggleEmergencyUnlock: (Boolean) -> Unit
) {
    val context = LocalContext.current
    var selectedPresetMin by remember { mutableIntStateOf(25) }
    var searchQuery by remember { mutableStateOf("") }
    var showAccessibilityDisclosure by remember { mutableStateOf(false) }
    var limitDialogTarget by remember { mutableStateOf<Triple<String, String, Int>?>(null) }

    val ruleMap = remember(state.blockedRules) { state.blockedRules.associateBy { it.packageName } }
    val appRows = remember(state.installedApps, state.blockedRules, searchQuery) {
        val merged = state.installedApps.map { app ->
            val rule = ruleMap[app.packageName]
            BlockedAppRule(
                packageName = app.packageName,
                appName = app.appName,
                isBlockedDuringFocus = rule?.isBlockedDuringFocus ?: false,
                dailyLimitMinutes = rule?.dailyLimitMinutes ?: 0
            )
        }.toMutableList()

        // Also include saved default rules not present on emulator/test phone
        val installedPkgs = state.installedApps.map { it.packageName }.toSet()
        state.blockedRules.filter { it.packageName !in installedPkgs }.forEach { merged.add(it) }

        val filtered = if (searchQuery.isBlank()) merged else {
            merged.filter { it.appName.contains(searchQuery, ignoreCase = true) }
        }
        filtered.sortedWith(
            compareByDescending<BlockedAppRule> { it.isBlockedDuringFocus || it.dailyLimitMinutes > 0 }
                .thenBy { it.appName.lowercase() }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column {
                Text(
                    text = "Focus & App Blocker",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Block distracting apps during study sessions or after daily limits",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Permission Setup Banner
        if (!state.hasAccessibilityPermission) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Enable App Blocker & Screen Time",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        PermissionRow(
                            label = "App Blocker + Usage Tracking (Accessibility)",
                            granted = state.hasAccessibilityPermission,
                            onEnable = { showAccessibilityDisclosure = true }
                        )
                        PermissionRow(
                            label = "Retroactive OS Usage Stats (Optional)",
                            granted = state.hasUsagePermission,
                            onEnable = { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
                        )
                        Text(
                            text = "When Accessibility is enabled, FocusStudy tracks screen time and enforces daily limits automatically — even without Android Usage Access. Android 13+ tip: if a toggle is restricted, open App Info → ⋮ → Allow restricted settings.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedButton(
                            onClick = {
                                context.startActivity(
                                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                        data = android.net.Uri.fromParts("package", context.packageName, null)
                                    }
                                )
                            },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                        ) {
                            Text("Open App Info", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        } else {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = EmeraldSuccess.copy(alpha = 0.12f)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = EmeraldSuccess, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "App blocker & screen-time tracking active",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = EmeraldSuccess
                            )
                            Text(
                                text = "Source: ${state.usageSource.label}" +
                                    if (!state.hasUsagePermission) " (no Usage Access needed)" else "",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // Focus Timer Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                shape = RoundedCornerShape(22.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    val totalSecs = (if (focusState.isActive) focusState.durationMinutes else selectedPresetMin) * 60
                    val remSecs = if (focusState.isActive) focusState.remainingSeconds else selectedPresetMin * 60
                    val progress = (remSecs.toFloat() / totalSecs.coerceAtLeast(1)).coerceIn(0f, 1f)

                    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(168.dp)) {
                        CircularProgressIndicator(
                            progress = { 1f },
                            modifier = Modifier.fillMaxSize(),
                            strokeWidth = 10.dp,
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            strokeCap = StrokeCap.Round
                        )
                        CircularProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxSize(),
                            strokeWidth = 10.dp,
                            color = if (focusState.isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
                            strokeCap = StrokeCap.Round
                        )
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = FocusSessionManager.formatTimer(remSecs),
                                fontSize = 36.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = when {
                                    focusState.isActive && focusState.isPaused -> "Paused"
                                    focusState.isActive -> "Blocking Active"
                                    else -> "Ready to Focus"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (focusState.isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    focusState.activeTopicTitle?.let { topic ->
                        Spacer(modifier = Modifier.height(10.dp))
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = topic,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }

                    if (!focusState.isActive) {
                        Spacer(modifier = Modifier.height(14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(15, 25, 45, 60).forEach { min ->
                                FilterChip(
                                    selected = selectedPresetMin == min,
                                    onClick = { selectedPresetMin = min },
                                    label = { Text("${min}m") }
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = { FocusSessionManager.startSession(selectedPresetMin) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Start Focus Session", fontWeight = FontWeight.SemiBold)
                        }
                    } else {
                        Spacer(modifier = Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = { FocusSessionManager.togglePause() },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(
                                    if (focusState.isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                                    contentDescription = null
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (focusState.isPaused) "Resume" else "Pause")
                            }
                            Button(
                                onClick = { FocusSessionManager.stopSession(false) },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = RoseError)
                            ) {
                                Icon(Icons.Rounded.Stop, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Stop")
                            }
                        }
                        if (focusState.blockCountThisSession > 0) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Distractions blocked this session: ${focusState.blockCountThisSession}",
                                style = MaterialTheme.typography.labelSmall,
                                color = AmberAccent,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        // Blocker Policy Switches
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(18.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Enforce daily app limits", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text("Block apps once their daily minute cap is hit", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = state.appLimitBlockingEnabled, onCheckedChange = onToggleLimitBlocking)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Allow 5-min emergency break", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text("Double-confirm pause inside block screen", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = state.emergencyUnlockAllowed, onCheckedChange = onToggleEmergencyUnlock)
                    }
                }
            }
        }

        // App list header & search
        item {
            Text(
                text = "Blocked Apps & Daily Limits (${state.blockedRules.count { it.isBlockedDuringFocus }} blocked)",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search installed apps…") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
        }

        items(appRows, key = { it.packageName }) { rule ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(14.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (rule.isBlockedDuringFocus) Icons.Rounded.Block else Icons.Rounded.Shield,
                        contentDescription = null,
                        tint = if (rule.isBlockedDuringFocus) RoseError else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clickable {
                                limitDialogTarget = Triple(rule.packageName, rule.appName, rule.dailyLimitMinutes)
                            }
                    ) {
                        Text(
                            text = rule.appName,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.Timer,
                                contentDescription = null,
                                modifier = Modifier.size(12.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (rule.dailyLimitMinutes > 0) "Daily limit: ${rule.dailyLimitMinutes}m (tap to edit)" else "Tap to set daily limit",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (rule.dailyLimitMinutes > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Switch(
                        checked = rule.isBlockedDuringFocus,
                        onCheckedChange = { checked ->
                            onToggleAppFocusBlock(rule.packageName, rule.appName, checked)
                        }
                    )
                }
            }
        }
    }

    if (showAccessibilityDisclosure) {
        AlertDialog(
            onDismissRequest = { showAccessibilityDisclosure = false },
            title = { Text("Enable App Blocker Service") },
            text = {
                Text(
                    "FocusStudy uses Android's Accessibility Service solely to detect when a distracting app you selected is opened, so it can show a focus reminder screen.\n\n" +
                        "Privacy promise: FocusStudy sets canRetrieveWindowContent=\"false\" and NEVER reads typed text, passwords, messages, or personal screen content."
                )
            },
            confirmButton = {
                Button(onClick = {
                    showAccessibilityDisclosure = false
                    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                }) {
                    Text("Continue to Settings")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAccessibilityDisclosure = false }) { Text("Not now") }
            }
        )
    }

    limitDialogTarget?.let { (pkg, name, currentLimit) ->
        DailyLimitDialog(
            appName = name,
            initialMinutes = currentLimit,
            onDismiss = { limitDialogTarget = null },
            onSave = { mins ->
                onUpdateAppDailyLimit(pkg, name, mins)
                limitDialogTarget = null
            }
        )
    }
}

@Composable
private fun PermissionRow(label: String, granted: Boolean, onEnable: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
        if (granted) {
            Text("Enabled", style = MaterialTheme.typography.labelSmall, color = EmeraldSuccess, fontWeight = FontWeight.Bold)
        } else {
            OutlinedButton(
                onClick = onEnable,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("Enable", style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun DailyLimitDialog(
    appName: String,
    initialMinutes: Int,
    onDismiss: () -> Unit,
    onSave: (Int) -> Unit
) {
    var minutes by remember { mutableFloatStateOf(initialMinutes.toFloat()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Daily Limit • $appName") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (minutes.toInt() == 0) "No daily limit" else "${minutes.toInt()} minutes per day",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Slider(
                    value = minutes,
                    onValueChange = { minutes = it },
                    valueRange = 0f..180f,
                    steps = 11
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0, 15, 30, 60).forEach { preset ->
                        FilterChip(
                            selected = minutes.toInt() == preset,
                            onClick = { minutes = preset.toFloat() },
                            label = { Text(if (preset == 0) "Off" else "${preset}m") }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(minutes.toInt()) }) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
