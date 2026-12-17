package com.sajid.freefall.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sajid.freefall.agent.AgentController
import com.sajid.freefall.agent.OrbState

@Composable
fun Onboarding(controller: AgentController, onDone: () -> Unit) {
    var page by rememberSaveable { mutableIntStateOf(0) }
    val context = LocalContext.current
    val state by controller.state.collectAsState()
    var micGranted by remember { mutableStateOf(hasMic(context)) }
    var micDenied by remember { mutableStateOf(false) }
    val askMic = rememberMicRequest { micGranted = it; micDenied = !it }
    val askScreen = rememberScreenRequest { }

    Column(
        Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        JarvisOrb(
            when (page) { 1 -> OrbState.LISTENING; 2 -> OrbState.EXECUTING; 3 -> OrbState.THINKING; else -> OrbState.IDLE },
            { 0.05f }, controller.settings.ecoAnimations, Modifier.size(if (page == 4) 130.dp else 230.dp),
        )
        AnimatedContent(page, label = "onboarding") { p ->
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (p) {
                    0 -> {
                        Text("SAJI JARVIS", fontSize = 32.sp, fontWeight = FontWeight.Bold, color = Cyan, letterSpacing = 4.sp)
                        Body("Your personal AI, ready to work with you.")
                        Body("Your Voice. Your Phone. Your Control.", Muted)
                    }
                    1 -> {
                        Title("Microphone")
                        Body("The microphone lets you talk naturally. Audio is streamed to Google Gemini only while a voice session is on, with a visible notification.")
                        if (micGranted) Body("Microphone allowed.", Mint)
                        else Button(askMic) { Text("Allow microphone") }
                        if (micDenied) Body("Not allowed yet. You can still type, or enable it in Android app settings.", Amber)
                    }
                    2 -> {
                        Title("Screen control")
                        Body("Accessibility lets Jarvis read buttons and tap, scroll, type and navigate for your requests. Sensitive actions always ask you first.")
                        Body("You switch it on yourself: Installed apps → SAJI JARVIS. If Android says \"restricted setting\", open this app's info page, tap ⋮ and allow restricted settings.", Muted)
                        if (state.screenControl) Body("Screen control is on.", Mint)
                        else Button({ openAccessibilitySettings(context) }) { Text("Enable Accessibility") }
                    }
                    3 -> {
                        Title("Screen sharing")
                        Body("Sharing lets Jarvis see what is on screen. Android asks for consent every time, a notification stays visible, and you can stop at any moment.")
                        if (state.screenOn) {
                            Body("Screen sharing is on.", Mint)
                            TextButton({ controller.stopScreen() }) { Text("Stop sharing") }
                        } else {
                            OutlinedButton(askScreen) { Text("Try the consent dialog") }
                        }
                    }
                    else -> {
                        Title("Connect Gemini")
                        Body("Create a key in Google AI Studio and paste it here.")
                        ConnectionForm(controller)
                    }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Button({ if (page < 4) page++ else { controller.stopScreen(); onDone() } }, Modifier.fillMaxWidth().height(52.dp)) {
            Text(when (page) { 0 -> "Get Started"; 4 -> "Launch Jarvis"; else -> "Continue" })
        }
        if (page > 0) TextButton({ page-- }) { Text("Back") }
    }
}

@Composable
private fun Title(text: String) = Text(text, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)

@Composable
private fun Body(text: String, color: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color(0xFFD7E1F5)) =
    Text(text, fontSize = 15.sp, color = color, textAlign = TextAlign.Center)
