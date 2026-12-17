package com.sajid.freefall.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sajid.freefall.agent.AgentController
import com.sajid.freefall.ai.GeminiProtocol
import com.sajid.freefall.ai.Network
import com.sajid.freefall.core.ExampleKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** API key, model and a real connection test, shared by onboarding and settings. */
@Composable
fun ConnectionForm(controller: AgentController, onSaved: () -> Unit = {}) {
    var key by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf(controller.settings.apiKey.isNotBlank()) }
    var model by remember { mutableStateOf(controller.settings.model) }
    var models by remember { mutableStateOf(emptyList<String>()) }
    var menu by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf("") }
    var testing by remember { mutableStateOf(false) }
    var showApiKey by remember { mutableStateOf(false) }
    var showCommands by remember { mutableStateOf(false) }
    var copiedCommand by remember { mutableStateOf("") }
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    // Keep this list data-only: these are copyable voice-command examples, not auto-executed actions.
    val commandExamples = listOf("Open wifi", "Open Bluetooth", "YouTube", "Volume", "Volume up", "Volume down", "Chromak.Bb8RN6JwoEIg_5ZgKKHAdtjvZgUoWCmiairzzbsZJEs4hyO2ww119")

    /** Only an explicit Save/Save and test action writes a non-empty field to encrypted storage. */
    fun save(): Boolean {
        var stored = true
        if (key.isNotBlank()) {
            if (!ExampleKey.mayStore(key, saved)) {
                result = "The demo key will not replace your saved API key. Clear saved configuration first if you want to test it."
                return false
            }
            stored = runCatching { controller.settings.apiKey = key }.isSuccess
            if (stored) {
                saved = true
                key = ""
            }
        }
        controller.settings.model = model
        controller.endSession()
        onSaved()
        return stored
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = if (showApiKey && key.isBlank() && saved) controller.settings.apiKey else key,
            onValueChange = { key = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text(if (saved) "Gemini API key (saved; type to replace)" else "Gemini API key") },
            visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    TextButton(onClick = {
                        val pasted = clipboard.getText()?.text.orEmpty()
                        if (pasted.isNotBlank()) {
                            key = pasted.trim()
                            result = "Clipboard content pasted. Tap Save and test to verify the API key."
                        } else {
                            result = "Clipboard is empty. Copy your API key first."
                        }
                    }) {
                        Text("📋")
                    }
                    TextButton(onClick = { showApiKey = !showApiKey }) {
                        Text(if (showApiKey) "Hide" else "Show")
                    }
                }
            },
        )
        OutlinedTextField(model, { model = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Live model ID") })
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(enabled = !testing, onClick = {
                val stored = save()
                if (!stored) {
                    result = "Could not save the key. Check Android Keystore and try again."
                } else {
                    testing = true
                    result = "Testing…"
                    scope.launch {
                        val apiKey = controller.settings.apiKey
                        val (text, list) = withContext(Dispatchers.IO) { testConnection(apiKey, model) }
                        result = text
                        models = list
                        testing = false
                    }
                }
            }) { Text("Save and test") }
            OutlinedButton(onClick = { result = if (save()) "Saved." else "Could not save the key." }) { Text("Save") }
            if (models.isNotEmpty()) {
                OutlinedButton(onClick = { menu = true }) { Text("Models") }
                DropdownMenu(menu, { menu = false }) {
                    models.forEach { m -> DropdownMenuItem({ Text(m) }, onClick = { model = m; menu = false; controller.settings.model = m }) }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            TextButton(onClick = {
                key = ExampleKey.VALUE
                model = GeminiProtocol.DEFAULT_MODEL
                result = "Example demo key filled in. It is deliberately invalid; tap Save and test to see the rejection. Your saved key is unchanged until you save."
            }) { Text("Add example") }
            TextButton(onClick = { showCommands = true }) { Text("▤ Commands") }
        }
        if (showCommands) {
            AlertDialog(
                onDismissRequest = { showCommands = false },
                title = { Text("Voice command examples") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        commandExamples.forEach { command ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(command, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                TextButton(onClick = {
                                    clipboard.setText(AnnotatedString(command))
                                    copiedCommand = command
                                    result = "Copied: $command"
                                }) { Text("📋 Copy") }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showCommands = false }) { Text("Done") }
                },
            )
        }
        if (result.isNotEmpty()) Text(result, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
        Text(
            "The key is encrypted with Android Keystore. A key kept on a phone can still be extracted by a determined " +
                "attacker; for production, paste a short-lived token (auth_tokens/…) issued by your own server.",
            fontSize = 12.sp, color = Muted,
        )
    }
}

/** Lists the account's Live models and checks the chosen model is among them. */
private fun testConnection(apiKey: String, model: String): Pair<String, List<String>> {
    if (apiKey.isBlank()) return "Enter an API key first." to emptyList()
    if (GeminiProtocol.isEphemeral(apiKey)) return "Short-lived token saved. It is checked when a session starts." to emptyList()
    return try {
        val models = Network.listLiveModels(apiKey)
        val id = model.trim().removePrefix("models/")
        val text = when {
            models.isEmpty() -> "The key works, but this account has no Live API model."
            id in models -> "Key accepted. $id is available for Live sessions."
            else -> "Key accepted, but '$id' is not in this account's Live models. Pick one with Models."
        }
        text to models
    } catch (e: Exception) {
        (e.message ?: "Connection failed.") to emptyList()
    }
}
