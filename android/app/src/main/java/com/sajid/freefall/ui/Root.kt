package com.sajid.freefall.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.sajid.freefall.agent.AgentController

private enum class Page { ONBOARDING, HOME, SETTINGS }

@Composable
fun JarvisRoot(controller: AgentController) {
    var page by rememberSaveable { mutableStateOf(if (controller.settings.onboarded) Page.HOME else Page.ONBOARDING) }
    JarvisTheme {
        RemoteFocus(controller.tv) {
        Surface(color = Night) {
            Crossfade(page, label = "page") { current ->
                when (current) {
                    Page.ONBOARDING -> Onboarding(controller) { controller.settings.onboarded = true; page = Page.HOME }
                    Page.HOME ->
                        if (controller.tv) TvHome(controller) { page = Page.SETTINGS }
                        else Home(controller) { page = Page.SETTINGS }
                    Page.SETTINGS -> {
                        BackHandler { page = Page.HOME }
                        SettingsScreen(controller) { page = Page.HOME }
                    }
                }
            }
        }
        }
    }
}
