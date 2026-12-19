package com.sajid.freefall.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sajid.freefall.agent.AgentController
import com.sajid.freefall.agent.UiState
import com.sajid.freefall.core.ConnectionState

@Composable
fun Home(controller: AgentController, openSettings: () -> Unit) {
    val state by controller.state.collectAsState()
    val context = LocalContext.current
    val askMic = rememberMicRequest { if (it) turnOn(context, controller) }
    val askScreen = rememberScreenRequest { }

    val eco = controller.settings.ecoAnimations
    NeonBackground(animate = !eco) {
        BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding()) {
            val startSize = minOf(maxWidth * 0.64f, 250.dp)
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 26.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                Header(state, controller.settings.model, eco)
                Spacer(Modifier.height(10.dp))
                NeonStartButton(startSize) { if (hasMic(context)) turnOn(context, controller) else askMic() }
                Spacer(Modifier.height(6.dp))
                NeonPill(
                    "Off", PillIcon.STOP, listOf(Color(0xFFFF2D55), Color(0xFF9E0C32)), listOf(Color(0xFFFF6A8A), Color(0xFFFF2D55)),
                    Modifier.fillMaxWidth(),
                ) { turnOff(controller) }
                NeonPill(
                    if (state.screenOn) "Stop screen share" else "Screen share", PillIcon.SCREEN,
                    listOf(Color(0xFF2E8BFF), Color(0xFF1C2CFF)), listOf(Color(0xFF7FE9FF), Color(0xFF3B6BFF)),
                    Modifier.fillMaxWidth(),
                ) { if (state.screenOn) controller.stopScreen() else askScreen() }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    AccessibilityGlyph()
                    Text(
                        if (!state.screenControl) "Press Start, then turn on SAiM in Accessibility." else state.status,
                        color = Color(0xFFC9D3EE), fontSize = 17.sp, textAlign = TextAlign.Center, modifier = Modifier.weight(1f),
                    )
                }
                state.error?.let { Card(Danger.copy(alpha = 0.14f)) { Text(it, color = Color(0xFFFFB4C0), fontSize = 13.sp) } }
                Spacer(Modifier.height(6.dp))
                NeonPill(
                    "Settings", PillIcon.GEAR, emptyList(), listOf(NeonCyanEdge, Color(0xFF9B4DFF), NeonCyanEdge),
                    Modifier.width(210.dp), height = 54.dp, fontSize = 20f, animatedBorder = true,
                ) { openSettings() }
                Spacer(Modifier.height(8.dp))
            }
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
private fun Header(state: UiState, model: String, eco: Boolean) {
    val (label, color) = when (val c = state.connection) {
        ConnectionState.Connected -> "Connected" to Mint
        ConnectionState.Connecting -> "Connecting" to Amber
        is ConnectionState.Reconnecting -> "Reconnecting" to Amber
        is ConnectionState.Failed -> c.kind.title to Danger
        ConnectionState.Disconnected -> (if (state.offline) "No internet" else "Ready") to Muted
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "SAiM",
            style = TextStyle(
                brush = Brush.horizontalGradient(listOf(Color(0xFF22E5F5), Color(0xFF3B8BFF), Color(0xFFB44DFF))),
                fontSize = 48.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 3.sp,
            ),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(14.dp).clip(CircleShape).background(color))
            Spacer(Modifier.width(10.dp))
            Text("$label · $model${if (eco) " · eco" else ""}", fontSize = 16.sp, color = Color(0xFFB7C3E4), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(2.dp))
        ModeBadge(if (state.offline) "OFFLINE MODE" else "ONLINE MODE", if (state.offline) Amber else Color(0xFF2BFF6A))
        if (state.micOn || state.screenOn) {
            Text(
                listOfNotNull(
                    "● MIC LIVE".takeIf { state.micOn },
                    "● LIVE MODE · MAX 5 MIN".takeIf { state.liveMode },
                    "● SCREEN SHARED".takeIf { state.screenOn },
                ).joinToString("   "),
                fontSize = 12.sp, color = Danger, fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun Card(color: Color = Panel, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(color).padding(14.dp)) { content() }
}

private val NeonCyanEdge = Color(0xFF22E5F5)
