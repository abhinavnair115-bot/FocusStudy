package com.focusstudy.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.focusstudy.app.data.SecureKeyStore

@Composable
fun SettingsDialog(
    hasApiKey: Boolean,
    initialScreenTimeGoal: Int,
    initialStudyGoal: Int,
    onDismiss: () -> Unit,
    onClearApiKey: () -> Unit,
    onSave: (apiKey: String, screenTimeGoal: Int, studyGoal: Int) -> Unit
) {
    var apiKey by remember { mutableStateOf("") }
    var keyError by remember { mutableStateOf<String?>(null) }
    var screenGoal by remember { mutableFloatStateOf(initialScreenTimeGoal.toFloat()) }
    var studyGoal by remember { mutableFloatStateOf(initialStudyGoal.toFloat()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("FocusStudy Settings") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = {
                        apiKey = it
                        keyError = null
                    },
                    label = {
                        Text(if (hasApiKey) "Gemini API Key (saved — enter to replace)" else "Gemini API Key")
                    },
                    placeholder = { Text("AIza...") },
                    isError = keyError != null,
                    supportingText = keyError?.let { msg -> { Text(msg) } },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        autoCorrect = false
                    ),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "Encrypted with Android Keystore (AES-256-GCM) and stored only on your device.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (hasApiKey) {
                    TextButton(onClick = onClearApiKey) {
                        Text("Remove saved API key", color = MaterialTheme.colorScheme.error)
                    }
                }

                Text(
                    text = "Daily Screen Time Limit Goal: ${screenGoal.toInt()} min",
                    style = MaterialTheme.typography.labelLarge
                )
                Slider(
                    value = screenGoal,
                    onValueChange = { screenGoal = it },
                    valueRange = 60f..480f,
                    steps = 13
                )

                Text(
                    text = "Daily Study Target: ${studyGoal.toInt()} min",
                    style = MaterialTheme.typography.labelLarge
                )
                Slider(
                    value = studyGoal,
                    onValueChange = { studyGoal = it },
                    valueRange = 30f..360f,
                    steps = 10
                )

                androidx.compose.material3.HorizontalDivider()
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = androidx.compose.ui.res.stringResource(com.focusstudy.app.R.string.developer_by),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = androidx.compose.ui.res.stringResource(com.focusstudy.app.R.string.developer_powered),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "FocusStudy v1.0.3",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val cleaned = SecureKeyStore.sanitizeApiKey(apiKey)
                if (cleaned.isNotEmpty() && !SecureKeyStore.isValidApiKeyFormat(cleaned)) {
                    keyError = "API key contains invalid characters or length."
                    return@Button
                }
                onSave(cleaned, screenGoal.toInt(), studyGoal.toInt())
            }) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
