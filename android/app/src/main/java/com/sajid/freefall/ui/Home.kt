package com.sajid.freefall.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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

    Column(
        Modifier.fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF0B1330), Night, Night)))
            .systemBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Header(state, controller.settings.model, controller.settings.ecoAnimations)
        Spacer(Modifier.height(24.dp))
        Button(
            { if (hasMic(context)) turnOn(context, controller) else askMic() },
            Modifier.size(200.dp), shape = CircleShape,
            colors = ButtonDefaults.buttonColors(containerColor = Cyan, contentColor = Night),
        ) { Text("▶ Start", fontSize = 32.sp, fontWeight = FontWeight.Bold) }
        HomeButton("■ Off", Danger) { turnOff(controller) }
        HomeButton(if (state.screenOn) "Stop screen share" else "🖥 Screen share", Electric) {
            if (state.screenOn) controller.stopScreen() else askScreen()
        }
        Text(
            if (!state.screenControl) "Press Start, then turn on SAiM in Accessibility. This is needed only once."
            else state.status,
            color = Muted, fontSize = 14.sp, textAlign = TextAlign.Center,
        )
        state.error?.let { Card(Danger.copy(alpha = 0.14f)) { Text(it, color = Color(0xFFFFB4C0), fontSize = 13.sp) } }
        Spacer(Modifier.height(32.dp))
        TextButton(openSettings) { Text("⚙ Settings") }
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
private fun HomeButton(text: String, color: Color, onClick: () -> Unit) {
    Button(
        onClick, Modifier.fillMaxWidth().height(60.dp), shape = RoundedCornerShape(30.dp),
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = Color.White),
    ) { Text(text, fontSize = 19.sp, fontWeight = FontWeight.SemiBold) }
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
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("SAiM", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Cyan, letterSpacing = 3.sp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(color))
                Spacer(Modifier.width(6.dp))
                Text("$label · $model${if (eco) " · eco" else ""}", fontSize = 11.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(
                if (state.offline) "OFFLINE MODE" else "ONLINE MODE",
                fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (state.offline) Amber else Mint,
            )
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
    }
}

@Composable
private fun Card(color: Color = Panel, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(color).padding(14.dp)) { content() }
}
