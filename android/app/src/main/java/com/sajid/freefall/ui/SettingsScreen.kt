package com.sajid.freefall.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.Role
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.clickable
import androidx.activity.compose.BackHandler
import androidx.compose.material3.Button
import android.app.StatusBarManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.widget.Toast
import android.view.inputmethod.InputMethodManager
import android.provider.Settings as AndroidSettings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.unit.sp
import com.sajid.freefall.agent.AgentController
import com.sajid.freefall.MainActivity
import com.sajid.freefall.R
import com.sajid.freefall.StartVoiceTileService
import com.sajid.freefall.StartVoiceWidgetProvider
import com.sajid.freefall.core.Metric
import java.text.DateFormat
import java.util.Date

private enum class Cat(val title: String, val glyph: String, val hint: String) {
    TV("SAiM TV settings", "📺", "Remote, mic button and TV options"),
    CONTROLS("Controls", "⌨", "Type a command, quick controls"),
    VOICE("Voice", "🎙", "Voice, wake words, background voice"),
    AI("AI configuration", "✨", "Model, key and connection"),
    SCREEN("Screen", "🖥", "Screen sharing and live vision"),
    ASSISTANT("Assistant", "🫧", "Floating orb, keyboard, quick access"),
    PERMS("Permissions", "🔐", "Microphone, accessibility, app info"),
    BRAIN("Learning and agent", "🧠", "Memory, confirmations, task history"),
    PERF("Performance", "⚡", "Memory, animation, battery"),
    PRIVACY("Privacy", "🛡", "Clear history and saved settings"),
}

private val VOICES = listOf("Puck", "Charon", "Kore", "Fenrir", "Aoede")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(controller: AgentController, onBack: () -> Unit) {
    val s = controller.settings
    val state by controller.state.collectAsState()
    val context = LocalContext.current
    var refresh by remember { mutableStateOf(0) }
    var voice by remember(refresh) { mutableStateOf(s.voice) }
    var speed by remember(refresh) { mutableStateOf(s.speed) }
    var language by remember(refresh) { mutableStateOf(s.language) }
    var interval by remember(refresh) { mutableStateOf(s.frameIntervalMs) }
    var history by remember(refresh) { mutableStateOf(controller.log.recent(20)) }
    var note by remember { mutableStateOf("") }
    var cat by rememberSaveable { mutableStateOf<Cat?>(null) }
    val askMic = rememberMicRequest { refresh++ }
    val askScreen = rememberScreenRequest { }

    Column(
        Modifier.fillMaxSize().background(Night).systemBarsPadding().imePadding()
            .verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        BackHandler(enabled = cat != null) { cat = null }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton({ if (cat != null) cat = null else onBack() }) { Text("←", fontSize = 24.sp) }
            Text(cat?.title ?: "Settings", fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
        if (cat == null) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Panel)) {
                val items = Cat.entries.filter { (it != Cat.TV || controller.tv) && (it != Cat.CONTROLS || !controller.tv) }
                items.forEachIndexed { i, c ->
                    Row(
                        Modifier.fillMaxWidth().clickable(role = Role.Button) { cat = c }.padding(horizontal = 18.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Text(c.glyph, fontSize = 22.sp, modifier = Modifier.width(32.dp), textAlign = TextAlign.Center)
                        Column(Modifier.weight(1f)) {
                            Text(c.title, fontSize = 17.sp, fontWeight = FontWeight.Medium)
                            Text(c.hint, fontSize = 12.sp, color = Muted)
                        }
                        Text("›", fontSize = 26.sp, color = Muted)
                    }
                    if (i < items.lastIndex) Box(Modifier.fillMaxWidth().padding(start = 66.dp).height(1.dp).background(Color(0x22FFFFFF)))
                }
            }
        }

        if (controller.tv && cat == Cat.TV) Section("SAiM TV SETTINGS") { TvSettings(controller) }

        if (!controller.tv && cat == Cat.CONTROLS) {
            Section("Controls") {
                var typed by remember { mutableStateOf("") }
                OutlinedTextField(typed, { typed = it }, Modifier.fillMaxWidth(), placeholder = { Text("Type a command, e.g. YouTube kholo") })
                Button({ controller.submitText(typed); typed = "" }, enabled = typed.isNotBlank()) { Text("Send") }
                QuickControls(controller)
            }
        }

        if (cat == Cat.VOICE) Section("Background voice") {
            Toggle("Persistent Voice Mode (continue voice after screen locks)", s.persistentVoiceMode, refresh) { s.persistentVoiceMode = it }
            Hint("When enabled, a session you started can keep listening with Android's foreground notification. Screen sharing is automatically stopped when the display locks. Stop SAiM manually to end the session. Android may still stop background services.")
        }

        if (cat == Cat.ASSISTANT) Section("Keyboard shortcuts") {
            OutlinedButton(onClick = {
                context.startActivity(Intent(AndroidSettings.ACTION_INPUT_METHOD_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }) { Text("Enable SAiM Keyboard in Android settings") }
            OutlinedButton(onClick = {
                (context.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker()
            }) { Text("Select SAiM Keyboard") }
            Hint("Advanced shortcuts work only in a focused text editor while SAiM Keyboard is enabled and selected. Not every app supports every shortcut.")
        }

        if (cat == Cat.ASSISTANT) Section("Default assistant") {
            OutlinedButton(onClick = { openAssistantSettings(context) }) { Text("Choose SAiM as the assistant app") }
            Hint("After this, the assistant button or gesture (TV remote voice button, phone power-button or corner swipe) opens SAiM's microphone.")
        }

        if (cat == Cat.ASSISTANT) Section("Quick access") {
            OutlinedButton(onClick = { requestSaimQuickTile(context) }) {
                Text("Add SAiM to Quick Settings")
            }
            OutlinedButton(onClick = { pinSaimWidget(context) }) {
                Text("Add SAiM Home Screen widget")
            }
            Hint("Quick Settings tile and widget start the SAiM voice session. Screen sharing still requires its separate Android consent.")
        }

        if (cat == Cat.ASSISTANT) Section("Floating assistant") {
            Toggle("Show the floating SAiM orb over other apps", s.floatingOrb, refresh) {
                s.floatingOrb = it
                controller.renderOverlay()
            }
            Hint(
                if (state.screenControl) "Tap the orb or Live button to give multiple commands in one session (up to 5 minutes). Say Stop or tap Stop to end it. Drag the orb to move it."
                else "The orb appears once Accessibility is on.",
            )
        }

        if (cat == Cat.AI) Section("AI configuration") {
            ConnectionForm(controller)
            Hint("Session: ${state.connection.javaClass.simpleName}. Tokens in current session: ${if (state.tokens > 0) state.tokens.toString() else "not reported yet"}.")
        }

        if (cat == Cat.VOICE) Section("Voice") {
            Hint("Changes apply to the next session.")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VOICES.forEach { v -> FilterChip(voice == v, { voice = v; s.voice = v; controller.endSession() }, { Text(v) }) }
            }
            Text("Speaking speed ${"%.2f".format(speed)}×", fontSize = 13.sp)
            Slider(speed, { speed = it }, valueRange = 0.75f..1.5f, onValueChangeFinished = { s.speed = speed })
            Toggle("Spoken replies", s.voiceReplies, refresh) { s.voiceReplies = it }
            Toggle("Hinglish conversation", s.hinglish, refresh) { s.hinglish = it; controller.endSession() }
            OutlinedTextField(language, { language = it; s.language = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Language when Hinglish is off") })
        }

        if (cat == Cat.SCREEN) Section("Screen") {
            OutlinedButton({ if (state.screenOn) controller.stopScreen() else askScreen() }) {
                Text(if (state.screenOn) "Stop screen sharing" else "Start screen sharing")
            }
            Toggle("Live Vision: continuously send fresh screen frames", s.continuousScreen, refresh) { s.continuousScreen = it }
            Text("Frame interval: ${interval} ms (Gemini Live limit: 1 FPS)", fontSize = 13.sp)
            Slider(interval.toFloat(), { interval = it.toInt() }, valueRange = 1000f..5000f, steps = 3, onValueChangeFinished = { s.frameIntervalMs = interval })
            Hint("Gemini Live receives discrete JPEG frames at 1 FPS. Faster H.264/WebRTC screen transport needs a separate receiver/signaling backend. Screen sharing always requires Android's consent.")
            Toggle("Privacy mode: never upload password or banking screens (needs Accessibility)", s.privacyMode, refresh) { s.privacyMode = it }
        }

        if (cat == Cat.PERMS) Section("Permissions") {
            Hint("Microphone: ${if (hasMic(context)) "allowed" else "not allowed"}")
            Hint("Accessibility: ${if (state.screenControl) "on" else "off"}")
            Hint("Screen sharing: ${if (state.screenOn) "active" else "off"}")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!hasMic(context)) OutlinedButton(askMic) { Text("Allow microphone") }
                OutlinedButton({ openAccessibilitySettings(context) }) { Text("Accessibility") }
                OutlinedButton({
                    context.startActivity(Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
                }) { Text("App info") }
            }
        }

        if (cat == Cat.VOICE) Section("Wake words") {
            Toggle("Answer only after a wake word", s.wakeWordEnabled, refresh) { s.wakeWordEnabled = it }
            Hint("Mic khula ho to aas paas ki baat par SAiM kuch nahi karega, jab tak yeh lafz na suna jaye. Stop hamesha kaam karta hai. Yeh awaaz pehchan nahi, jo bhi lafz bole usay SAiM sunega. Komma se alag karein.")
            var words by remember { mutableStateOf(s.wakeWords) }
            OutlinedTextField(words, { words = it; s.wakeWords = it }, Modifier.fillMaxWidth(), label = { Text("Wake words") })
        }

        if (cat == Cat.BRAIN) Section("Learning brain") {
            Toggle("Remember successful task patterns on this device", s.learningEnabled, refresh) { s.learningEnabled = it }
            Hint("SAiM saves short, screened request labels and safe tool names only. It does not save typed text, screen contents, passwords or action arguments. Similar future requests can use these notes as hints, but SAiM must inspect the current screen and follow normal confirmations. This is local memory, not AI model training.")
            Hint("Saved workflow patterns: ${controller.learning.count()}")
            Hint("Apne lafz sikhayein: bolein \"yt ka matlab youtube\". Sikhe hue lafz: ${controller.shortcuts.all.entries.joinToString { "${it.key}=${it.value}" }.ifEmpty { "koi nahi" }}")
            OutlinedButton({ controller.clearLearning(); refresh++; note = "Learning memory cleared." }) { Text("Clear learning memory") }
        }

        if (cat == Cat.BRAIN) Section("Agent") {
            Toggle("Instant local commands (scroll, back, open…)", s.instantCommands, refresh) { s.instantCommands = it }
            Toggle("Confirm every action", s.confirmEveryAction, refresh) { s.confirmEveryAction = it }
            Hint("Sending, calling, buying, deleting, publishing and banking actions always ask first. Stop cancels the queue, silences speech and blocks further actions until you speak or type again.")
            Text("Task history", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            if (history.isEmpty()) Hint("No actions yet.")
            val time = DateFormat.getTimeInstance(DateFormat.SHORT)
            history.forEach { Hint("${time.format(Date(it.time))}  ${if (it.ok) "✓" else "✕"}  ${it.note}") }
        }

        if (cat == Cat.PERF) Section("Performance") {
            Toggle("Low-memory mode (smaller frames)", s.lowMemory, refresh) { s.lowMemory = it }
            Toggle("Battery-saving animation", s.ecoAnimations, refresh) { s.ecoAnimations = it }
            Toggle("Higher frame quality", s.highQualityFrames, refresh) { s.highQualityFrames = it }
            OutlinedButton({
                context.startActivity(Intent(AndroidSettings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }) { Text("Android battery settings") }
            Text("Measured on this phone", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Metric.entries.forEach { m ->
                val stats = controller.metrics.stats(m)
                Hint(
                    if (stats == null) "${m.label}: no samples"
                    else "${m.label}: median ${stats.median} ms, p95 ${stats.p95?.let { "$it ms" } ?: "needs 20 samples"} (n=${stats.count})",
                )
            }
            val runtime = Runtime.getRuntime()
            Hint("App heap in use: ${(runtime.totalMemory() - runtime.freeMemory()) / 1_048_576} MB")
            TextButton({ refresh++ }) { Text("Refresh") }
        }

        if (cat == Cat.PRIVACY) Section("Privacy") {
            OutlinedButton({ controller.clearHistory(); refresh++; note = "Session history cleared." }) { Text("Clear session history and task logs") }
            OutlinedButton({ controller.clearConfiguration(); refresh++; note = "Saved configuration and API key deleted." }) { Text("Clear saved configuration") }
            if (note.isNotEmpty()) Hint(note)
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Panel).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Cyan)
        content()
    }
}

@Composable
private fun Hint(text: String) = Text(text, fontSize = 12.sp, color = Muted)

@Composable
private fun Toggle(label: String, initial: Boolean, refresh: Int, onChange: (Boolean) -> Unit) {
    var checked by remember(refresh) { mutableStateOf(initial) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), fontSize = 14.sp)
        Switch(checked, { checked = it; onChange(it) })
    }
}

@Suppress("NewApi")
private fun requestSaimQuickTile(context: android.content.Context) {
    if (Build.VERSION.SDK_INT < 33) {
        Toast.makeText(context, "Quick Settings tile needs Android 13 or newer.", Toast.LENGTH_LONG).show()
        return
    }
    val manager = context.getSystemService(StatusBarManager::class.java)
    if (manager == null) {
        Toast.makeText(context, "Quick Settings tile is unavailable on this device.", Toast.LENGTH_LONG).show()
        return
    }
    manager.requestAddTileService(
        ComponentName(context, StartVoiceTileService::class.java),
        "SAiM",
        Icon.createWithResource(context, R.drawable.ic_notification),
        context.mainExecutor,
    ) { result ->
        val message = when (result) {
            StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> "SAiM tile added."
            StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> "SAiM tile is already added."
            else -> "SAiM tile was not added. You can add it from Quick Settings edit."
        }
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
    }
}

@Suppress("NewApi")
private fun pinSaimWidget(context: android.content.Context) {
    if (Build.VERSION.SDK_INT < 26) {
        Toast.makeText(context, "Home Screen widget pinning is unavailable.", Toast.LENGTH_LONG).show()
        return
    }
    val manager = AppWidgetManager.getInstance(context)
    val provider = ComponentName(context, StartVoiceWidgetProvider::class.java)
    if (!manager.isRequestPinAppWidgetSupported || !manager.requestPinAppWidget(provider, null, null)) {
        Toast.makeText(context, "Open your launcher's Widgets list and add SAiM.", Toast.LENGTH_LONG).show()
    }
}
