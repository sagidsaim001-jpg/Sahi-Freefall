package com.sajid.freefall

import android.content.Intent
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.sajid.freefall.agent.AgentController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

/** User-invoked Quick Settings entry point for SAiM voice sessions. */
class StartVoiceTileService : TileService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onStartListening() {
        super.onStartListening()
        scope.coroutineContext.cancelChildren()
        scope.launch {
            AgentControllerState.collect(this@StartVoiceTileService) { active ->
                val tile = qsTile ?: return@collect
                tile.label = "SAiM"
                tile.subtitle = if (active) "Active · tap to stop" else "Tap to start"
                tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
                tile.updateTile()
            }
        }
    }

    override fun onStopListening() {
        scope.coroutineContext.cancelChildren()
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        val controller = com.sajid.freefall.JarvisApp.controller(this)
        val state = controller.state.value
        if (state.liveMode || state.micOn || state.screenOn) {
            controller.stopByUser()
            return
        }
        val intent = Intent(this, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_START_VOICE, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        startActivityAndCollapse(intent)
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}

/** Avoid retaining an Activity in the tile's flow collector. */
private object AgentControllerState {
    suspend fun collect(service: StartVoiceTileService, emit: (Boolean) -> Unit) {
        com.sajid.freefall.JarvisApp.controller(service).state.collect { state ->
            emit(state.liveMode || state.micOn || state.screenOn)
        }
    }
}
