package com.sajid.freefall.ui

import android.app.Activity
import android.content.pm.PackageManager
import android.view.accessibility.AccessibilityManager
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.ripple.RippleAlpha
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.RippleConfiguration
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sajid.freefall.agent.AgentController
import com.sajid.freefall.agent.RemoteShortcut

/** Makes D-pad focus clearly visible on the screens shared with the phone. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemoteFocus(tv: Boolean, content: @Composable () -> Unit) {
    if (!tv) return content()
    CompositionLocalProvider(
        LocalRippleConfiguration provides RippleConfiguration(
            color = Color.White,
            rippleAlpha = RippleAlpha(draggedAlpha = 0.2f, focusedAlpha = 0.4f, hoveredAlpha = 0.1f, pressedAlpha = 0.3f),
        ),
        content = content,
    )
}

/** A large button with a bright border and slight growth while the remote is on it. */
@Composable
fun TvButton(text: String, modifier: Modifier = Modifier, color: Color = Panel, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    var pulse = 0f
    if (focused) {
        val animated by rememberInfiniteTransition(label = "tvFocus")
            .animateFloat(0f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "tvPulse")
        pulse = animated
    }
    Button(
        onClick,
        modifier.height(64.dp).widthIn(min = 180.dp).onFocusChanged { focused = it.isFocused }
            .scale(if (focused) 1.08f + 0.04f * pulse else 1f),
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = Color.White),
        border = BorderStroke(if (focused) 4.dp + 3.dp * pulse else 1.dp, if (focused) lerp(Color.White, Cyan, pulse) else Muted),
    ) { Text(text, fontSize = 22.sp, fontWeight = if (focused) FontWeight.Bold else FontWeight.Normal) }
}

/** The television home screen: large text and three remote-sized buttons. */
@Composable
fun TvHome(controller: AgentController, openSettings: () -> Unit) {
    val state by controller.state.collectAsState()
    val context = LocalContext.current
    val startFocus = remember { FocusRequester() }
    fun start() {
        turnOn(context, controller)
        if (controller.state.value.screenControl) {
            controller.openInteraction()
            // Step aside so requests act on the screen behind.
            (context as? Activity)?.moveTaskToBack(true)
        }
    }
    val askMic = rememberMicRequest { if (it) start() }
    val askScreen = rememberScreenRequest { }
    LaunchedEffect(Unit) { runCatching { startFocus.requestFocus() } }

    NeonBackground(animate = !controller.settings.ecoAnimations) {
        Column(
            Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 24.dp).verticalScroll(rememberScrollState()).testTag("tv-home"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                "SAiM",
                style = TextStyle(
                    brush = Brush.horizontalGradient(listOf(Color(0xFF22E5F5), Color(0xFF3B8BFF), Color(0xFFB44DFF))),
                    fontSize = 44.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 6.sp,
                ),
            )
            ModeBadge(if (state.offline) "OFFLINE MODE" else "ONLINE MODE", if (state.offline) Amber else Color(0xFF2BFF6A))
            NeonStartButton(220.dp, Modifier.focusRequester(startFocus)) {
                if (hasMic(context)) start() else askMic()
            }
            NeonPill(
                "Off", PillIcon.STOP, listOf(Color(0xFFFF2D55), Color(0xFF9E0C32)), listOf(Color(0xFFFF6A8A), Color(0xFFFF2D55)),
                Modifier.width(460.dp),
            ) { turnOff(controller) }
            NeonPill(
                if (state.screenOn) "Stop screen share" else "Screen share", PillIcon.SCREEN,
                listOf(Color(0xFF2E8BFF), Color(0xFF1C2CFF)), listOf(Color(0xFF7FE9FF), Color(0xFF3B6BFF)),
                Modifier.width(460.dp),
            ) { if (state.screenOn) controller.stopScreen() else askScreen() }
            Text(state.status, fontSize = 22.sp, textAlign = TextAlign.Center, color = Color(0xFFC9D3EE))
            if (state.micOn) Text("● MIC LIVE", fontSize = 18.sp, color = Danger)
            state.error?.let { Text(it, fontSize = 20.sp, color = Danger, textAlign = TextAlign.Center) }
            if (!state.screenControl) Text("Press Start and turn on Accessibility. This is needed only once.", fontSize = 20.sp, color = Amber)
            NeonPill(
                "TV Settings", PillIcon.GEAR, emptyList(), listOf(Color(0xFF22E5F5), Color(0xFF9B4DFF), Color(0xFF22E5F5)),
                Modifier.width(280.dp), height = 56.dp, animatedBorder = true,
            ) { openSettings() }
        }
    }
}

/** True when another accessibility service also asks for remote keys. */
private fun otherKeyFilter(context: Context): Boolean =
    context.getSystemService(AccessibilityManager::class.java)
        ?.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
        .orEmpty()
        .any { it.resolveInfo?.serviceInfo?.packageName != context.packageName && it.flags and AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS != 0 }

/** The "SAiM TV SETTINGS" section. */
@Composable
fun TvSettings(controller: AgentController) {
    val state by controller.state.collectAsState()
    val remote by controller.remote.state.collectAsState()
    val context = LocalContext.current
    var mic by remember { mutableStateOf(hasMic(context)) }
    var orb by remember { mutableStateOf(controller.settings.floatingOrb) }
    val askMic = rememberMicRequest { mic = it }
    val hasMicHardware = context.packageManager.hasSystemFeature(PackageManager.FEATURE_MICROPHONE)

    // Leaving the screen ends any setup that is still waiting for a key.
    DisposableEffect(Unit) { onDispose { controller.remote.cancel() } }

    Line("Accessibility: ${if (state.screenControl) "connected" else "not connected"}")
    Line("Voice permission: ${if (mic) "allowed" else "not allowed"}")
    if (!hasMicHardware) Line("This TV reports no microphone. Voice needs a microphone that apps can use; many remote microphones are not.", Amber)
    Line(
        "Floating assistant: " + when {
            !state.screenControl -> "waiting for Accessibility"
            orb -> "shown"
            else -> "hidden"
        },
    )
    Line("Remote button: ${remote.assigned?.let(controller.remote::name) ?: "not set"}")
    Line("Setup dabao, phir remote ka woh button press karo jisse SAiM voice start karni hai.")
    if (otherKeyFilter(context)) Line("Another accessibility service also reads remote keys and may take the button first.", Amber)

    if (!state.screenControl) TvButton("Enable Accessibility") { openAccessibilitySettings(context) }
    if (!mic) TvButton("Allow microphone", onClick = askMic)

    when {
        remote.mode == RemoteShortcut.Mode.CAPTURE && remote.detected != null -> {
            Line(remote.message, Cyan)
            TvButton("Save this button", color = Color(0xFF0882A0)) { controller.remote.confirm() }
            TvButton("Choose another") { controller.remote.startCapture() }
            TvButton("Cancel") { controller.remote.cancel() }
        }
        remote.mode != RemoteShortcut.Mode.NORMAL -> {
            Line(remote.message, Cyan)
            TvButton("Cancel") { controller.remote.cancel() }
        }
        else -> {
            if (remote.message.isNotEmpty()) Line(remote.message, Cyan)
            if (state.screenControl) {
                TvButton("Remote button set karo (TV)") { controller.remote.startCapture() }
                if (remote.assigned != null) {
                    TvButton("Remote button test karo") { controller.remote.startTest() }
                    TvButton("Remote button reset karo") { controller.remote.reset() }
                }
            } else {
                Line("Turn on Accessibility to set up a remote button.")
            }
        }
    }

    Line("Remote ka voice (mic) button: SAiM ko default assistant bana dein, phir wo button seedha SAiM ka mic kholega.")
    TvButton("Assistant app chunein") { openAssistantSettings(context) }
    Setting("Remote shortcut", remote.enabled) { controller.remote.setEnabled(it) }
    TvQuickControls(controller)
    Setting("Show floating orb", orb) {
        orb = it
        controller.settings.floatingOrb = it
        controller.renderOverlay()
    }
}

@Composable
private fun Line(text: String, color: Color = Color.Unspecified) = Text(text, fontSize = 20.sp, color = color)

@Composable
private fun Setting(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    TvButton("$label: ${if (checked) "On" else "Off"}") { onChange(!checked) }
}
