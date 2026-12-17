package com.sajid.freefall.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sajid.freefall.agent.AgentController
import com.sajid.freefall.agent.TimelineItem
import com.sajid.freefall.agent.UiState
import com.sajid.freefall.core.ConnectionState

@Composable
fun Home(controller: AgentController, openSettings: () -> Unit) {
    val state by controller.state.collectAsState()
    val level = controller.level.collectAsState()
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    var typing by rememberSaveable { mutableStateOf(false) }
    var input by rememberSaveable { mutableStateOf("") }
    var expanded by rememberSaveable { mutableStateOf(false) }
    val askMic = rememberMicRequest { if (it) controller.startVoice() }
    val askScreen = rememberScreenRequest { }
    fun buzz() = haptics.performHapticFeedback(HapticFeedbackType.LongPress)

    LaunchedEffect(state.confirmation) { if (state.confirmation != null) buzz() }

    Column(
        Modifier.fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF0B1330), Night, Night)))
            .systemBarsPadding().imePadding().padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Header(state, controller.settings.model, controller.settings.ecoAnimations, openSettings)

        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            JarvisOrb(state.orb, { level.value }, controller.settings.ecoAnimations, Modifier.fillMaxWidth(0.62f).aspectRatio(1.1f))
            Text(state.status, fontSize = 17.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
            if (state.transcript.isNotEmpty()) {
                Text("“${state.transcript}”", color = Muted, fontSize = 14.sp, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            state.error?.let { Card(Danger.copy(alpha = 0.14f)) { Text(it, color = Color(0xFFFFB4C0), fontSize = 13.sp) } }
            if (state.reply.isNotEmpty()) Card { Text(state.reply, fontSize = 15.sp) }
            if (!state.screenControl) {
                Card(Amber.copy(alpha = 0.12f)) {
                    Text(
                        if (controller.settings.accessibilityWasConnected) "Accessibility was disconnected, so the floating orb is hidden. Turn SAJI JARVIS on again to reconnect."
                        else "Screen control is off. Jarvis can talk, but cannot act on the phone.",
                        fontSize = 13.sp,
                    )
                    TextButton({ openAccessibilitySettings(context) }) { Text("Enable Accessibility") }
                }
            }
            QuickControls(controller)
            if (state.timeline.isNotEmpty()) Timeline(state.timeline, expanded) { expanded = !expanded }
        }

        AnimatedVisibility(typing) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(input, { input = it }, Modifier.weight(1f), placeholder = { Text("YouTube kholo…") }, maxLines = 3)
                Spacer(Modifier.width(8.dp))
                Button({ controller.submitText(input); input = "" }, enabled = input.isNotBlank()) { Text("Send") }
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RoundControl("⌨", "Keyboard", typing, Electric) { typing = !typing }
            RoundControl("🖥", if (state.screenOn) "Sharing" else "Screen", state.screenOn, Mint) {
                buzz()
                if (state.screenOn) controller.stopScreen() else askScreen()
            }
            RoundControl("🎙", if (state.micOn) "Live" else "Talk", state.micOn, Cyan, big = true) {
                buzz()
                when {
                    state.micOn -> controller.endSession()
                    hasMic(context) -> controller.startVoice()
                    else -> askMic()
                }
            }
            RoundControl("■", "Stop", true, Danger) { buzz(); controller.stopByUser() }
        }
    }

    state.confirmation?.let { request ->
        AlertDialog(
            onDismissRequest = { controller.answerConfirmation(false) },
            title = { Text("Confirm: ${request.action}") },
            text = { Text("App: ${request.appPackage}\n\n${request.details}\n\n${request.reason}") },
            confirmButton = { Button({ controller.answerConfirmation(true) }) { Text("Confirm") } },
            dismissButton = { TextButton({ controller.answerConfirmation(false) }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Header(state: UiState, model: String, eco: Boolean, openSettings: () -> Unit) {
    val (label, color) = when (val c = state.connection) {
        ConnectionState.Connected -> "Connected" to Mint
        ConnectionState.Connecting -> "Connecting" to Amber
        is ConnectionState.Reconnecting -> "Reconnecting" to Amber
        is ConnectionState.Failed -> c.kind.title to Danger
        ConnectionState.Disconnected -> "Offline" to Muted
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("SAJI JARVIS", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Cyan, letterSpacing = 3.sp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(color))
                Spacer(Modifier.width(6.dp))
                Text("$label · $model${if (eco) " · eco" else ""}", fontSize = 11.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (state.micOn || state.screenOn) {
                Text(
                    listOfNotNull(
                        "● MIC LIVE".takeIf { state.micOn },
                        "● LIVE MODE · MAX 5 MIN".takeIf { state.liveMode },
                        "● SCREEN SHARED".takeIf { state.screenOn },
                    ).joinToString("   "),
                    fontSize = 11.sp, color = Danger, fontWeight = FontWeight.Bold,
                )
            }
        }
        TextButton(openSettings) { Text("⚙ Settings") }
    }
}

@Composable
private fun Card(color: Color = Panel, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(color).padding(14.dp)) { content() }
}

@Composable
private fun Timeline(items: List<TimelineItem>, expanded: Boolean, toggle: () -> Unit) {
    Card {
        Row(Modifier.fillMaxWidth().clickable(onClick = toggle)) {
            Text("Actions", Modifier.weight(1f), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            Text(if (expanded) "Hide" else "Show all (${items.size})", fontSize = 12.sp, color = Cyan)
        }
        for (item in if (expanded) items else items.takeLast(2)) {
            val (mark, color) = when (item.status) {
                TimelineItem.Status.QUEUED -> "○" to Muted
                TimelineItem.Status.RUNNING -> "◉" to Cyan
                TimelineItem.Status.DONE -> "✓" to Mint
                TimelineItem.Status.FAILED -> "✕" to Danger
            }
            Spacer(Modifier.height(6.dp))
            Text("$mark ${item.title}", color = color, fontSize = 13.sp)
            if (expanded && item.detail.isNotEmpty()) Text(item.detail, color = Muted, fontSize = 11.sp)
        }
    }
}

@Composable
private fun RoundControl(icon: String, label: String, active: Boolean, color: Color, big: Boolean = false, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Button(
            onClick, Modifier.size(if (big) 76.dp else 56.dp), shape = CircleShape,
            contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp),
            colors = ButtonDefaults.buttonColors(containerColor = if (active) color else Panel, contentColor = if (active) Night else color),
        ) { Text(icon, fontSize = if (big) 28.sp else 20.sp) }
        Text(label, fontSize = 11.sp, color = Muted)
    }
}
