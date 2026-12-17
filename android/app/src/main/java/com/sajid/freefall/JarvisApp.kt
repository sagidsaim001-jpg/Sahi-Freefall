package com.sajid.freefall

import android.app.Application
import android.content.Context
import com.sajid.freefall.agent.AgentController
import com.sajid.freefall.agent.ExitRecorder

class JarvisApp : Application() {
    val controller: AgentController by lazy { AgentController(this) }

    override fun onCreate() {
        super.onCreate()
        ExitRecorder.install(this)
    }

    companion object {
        fun controller(context: Context): AgentController = (context.applicationContext as JarvisApp).controller
    }
}
