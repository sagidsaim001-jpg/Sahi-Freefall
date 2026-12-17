package com.sajid.freefall.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sajid.freefall.agent.AgentController

private class Control(val icon: String, val label: String, val run: () -> Unit)

private fun AgentController.volume(action: String) = quickAction("set_volume", mapOf("action" to action, "stream" to "media"))
private fun AgentController.media(action: String) = quickAction("media_control", mapOf("action" to action))

/** One-tap device controls in a glass card. They work offline, without Gemini. */
@Composable
fun QuickControls(controller: AgentController) {
    var muted by rememberSaveable { mutableStateOf(false) }
    var torch by rememberSaveable { mutableStateOf(false) }
    val rows = listOf(
        listOf(
            Control("🔉", "Vol down") { controller.volume("down") },
            Control(if (muted) "🔇" else "🔈", if (muted) "Unmute" else "Mute") {
                controller.volume(if (muted) "unmute" else "mute")
                muted = !muted
            },
            Control("🔊", "Vol up") { controller.volume("up") },
        ),
        listOf(
            Control("⏮", "Previous") { controller.media("previous") },
            Control("⏯", "Play / Pause") { controller.media("play_pause") },
            Control("⏭", "Next") { controller.media("next") },
        ),
        listOf(
            Control("🔅", "Dimmer") { controller.quickAction("set_brightness", mapOf("action" to "down")) },
            Control("🔦", if (torch) "Torch off" else "Torch") {
                torch = !torch
                controller.quickAction("set_torch", mapOf("state" to if (torch) "on" else "off"))
            },
            Control("🔆", "Brighter") { controller.quickAction("set_brightness", mapOf("action" to "up")) },
        ),
    )
    val shape = RoundedCornerShape(24.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape)
            .background(Brush.linearGradient(listOf(Color(0xFF14204A), Panel)))
            .border(1.dp, Brush.linearGradient(listOf(Cyan.copy(alpha = 0.7f), Violet.copy(alpha = 0.7f))), shape)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("QUICK CONTROLS", fontSize = 11.sp, color = Cyan, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
        for (row in rows) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (control in row) {
                    Button(
                        control.run, Modifier.weight(1f).height(66.dp), shape = RoundedCornerShape(18.dp),
                        contentPadding = PaddingValues(4.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.07f), contentColor = Color.White),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(control.icon, fontSize = 20.sp)
                            Text(control.label, fontSize = 11.sp, color = Muted, textAlign = TextAlign.Center, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

/** The same media and volume controls as remote-sized buttons. */
@Composable
fun TvQuickControls(controller: AgentController) {
    val rows = listOf(
        listOf(
            Control("🔉", "Vol down") { controller.volume("down") },
            Control("🔇", "Mute") { controller.volume("mute") },
            Control("🔊", "Vol up") { controller.volume("up") },
        ),
        listOf(
            Control("⏮", "Previous") { controller.media("previous") },
            Control("⏯", "Play / Pause") { controller.media("play_pause") },
            Control("⏭", "Next") { controller.media("next") },
        ),
    )
    for (row in rows) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            for (control in row) TvButton("${control.icon} ${control.label}", Modifier.weight(1f), onClick = control.run)
        }
    }
}
