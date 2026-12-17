package com.sajid.freefall.agent

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.sajid.freefall.AgentAccessibilityService
import com.sajid.freefall.ScreenCaptureService
import com.sajid.freefall.VoiceSessionService
import com.sajid.freefall.ai.GeminiProtocol
import com.sajid.freefall.ai.Instruction
import com.sajid.freefall.ai.Network
import com.sajid.freefall.audio.MicCapture
import com.sajid.freefall.audio.PcmPlayer
import com.sajid.freefall.core.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

enum class OrbState { IDLE, LISTENING, THINKING, EXECUTING, SPEAKING, PAUSED, ERROR }

data class TimelineItem(val id: String, val title: String, val detail: String, val status: Status) {
    enum class Status { QUEUED, RUNNING, DONE, FAILED }
}

data class UiState(
    val orb: OrbState = OrbState.IDLE,
    val status: String = "Ready when you are.",
    val connection: ConnectionState = ConnectionState.Disconnected,
    val micOn: Boolean = false,
    val screenOn: Boolean = false,
    val screenControl: Boolean = false,
    val transcript: String = "",
    val reply: String = "",
    val error: String? = null,
    val timeline: List<TimelineItem> = emptyList(),
    val confirmation: ConfirmRequest? = null,
    val tokens: Int = 0,
    val busy: Boolean = false,
)

/**
 * Connects the two brains: Gemini Live (reasoning) and the local engine (routing, safety, execution).
 * All state changes happen on the main thread; audio, network and capture use their own threads.
 */
class AgentController(private val context: Context) {
    val settings = Settings(context)
    val log = TaskLog(context)
    val metrics = LatencyTracker()

    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(UiState(screenControl = AgentAccessibilityService.instance != null))
    val state: StateFlow<UiState> = _state.asStateFlow()

    /** Microphone or speaker loudness for the orb; separate so it does not recompose the screen. */
    private val _level = MutableStateFlow(0f)
    val level: StateFlow<Float> = _level.asStateFlow()

    private var session: LiveSession? = null
    private var mic: MicCapture? = null
    private var player: PcmPlayer? = null
    private var micWanted = false
    @Volatile private var latestFrame: ByteArray? = null
    private var screenService: ScreenCaptureService? = null
    private var pendingText: String? = null

    private var confirmation: CompletableDeferred<Boolean>? = null
    private var stopLatch = false
    private var stoppedAt = 0L

    private var utterance = ""
    private var reply = ""
    private var newTurn = true
    private var routeJob: Job? = null
    private val recentLocal = HashMap<String, Pair<Long, ToolResult?>>()
    private val modelRan = HashMap<String, Long>()
    private var lastPieceAt = 0L

    private val endpoint = SpeechEndpoint()
    private var speechEndedAt = 0L
    private var speechStartedAt = 0L
    private val firstSeen = HashSet<Metric>()

    private val executor = ActionExecutor(Device(), ConfirmationGate { askUser(it) })
    private val startedAt = HashMap<String, Long>()
    private val queue = ActionQueue(
        scope,
        execute = { call -> runCall(call) },
        onStart = { call ->
            startedAt[call.id] = SystemClock.uptimeMillis()
            updateItem(call, TimelineItem.Status.RUNNING, "")
            refresh("Executing: ${describe(call)}")
        },
        onDone = { call, result -> finished(call, result) },
    )

    /** Uses whichever accessibility service instance is alive at the time of the call. */
    private inner class Device : DeviceControl {
        private val service get() = AgentAccessibilityService.instance
        override fun isReady() = service != null
        override fun snapshot() = service?.snapshot()
        override suspend fun click(element: UiElement) = service?.click(element) ?: false
        override suspend fun tapAt(x: Int, y: Int) = service?.tapAt(x, y) ?: false
        override suspend fun scroll(direction: String) = service?.scroll(direction) ?: false
        override suspend fun setText(element: UiElement, text: String) = service?.setText(element, text) ?: false
        override suspend fun submit(element: UiElement) = service?.submit(element) ?: false
        override fun back() = service?.back() ?: false
        override fun home() = service?.home() ?: false
        override fun installedApps() = service?.installedApps().orEmpty()
        override fun launch(packageName: String) = service?.launch(packageName) ?: false
        override fun openScreen(screen: String) = service?.openScreen(screen) ?: false
        override suspend fun settle() { service?.settle() }
        override fun captureFrame() = sendLatestFrame()
    }

    // ---- session ----

    private fun ensureSession(): Boolean {
        session?.let {
            if (it.state !is ConnectionState.Failed) return true
            it.stop()
        }
        val key = settings.apiKey
        if (key.isBlank()) {
            fail("Add your Gemini API key in Settings first.")
            return false
        }
        val model = settings.model
        val voice = settings.voice
        val instruction = Instruction.build(settings.language, settings.hinglish)
        session = LiveSession(
            scope,
            open = { listener -> Network.webSocket(key, main, listener) },
            setupMessage = { handle -> GeminiProtocol.setup(model, voice, instruction, handle) },
            parse = GeminiProtocol::parse,
            onState = ::onConnection,
            onEvent = ::onServerEvent,
            clock = SystemClock::uptimeMillis,
            onReconnected = { metrics.record(Metric.RECONNECT, it) },
        ).also { it.start() }
        return true
    }

    /** Starts the foreground service first; the microphone opens once Android accepts it. */
    fun startVoice() {
        if (micWanted) return
        micWanted = true
        stopLatch = false
        if (!ensureSession()) {
            micWanted = false
            return
        }
        VoiceSessionService.start(context)
    }

    fun onVoiceServiceReady() {
        if (!micWanted || mic != null) return
        player()
        mic = MicCapture(
            onChunk = { pcm, level ->
                val s = session
                main.post {
                    if (mic == null) return@post
                    s?.send(GeminiProtocol.audio(pcm))
                    onMicLevel(level)
                }
            },
            onError = { message -> main.post { fail(message); stopVoice() } },
        ).also { it.start() }
        _state.update { it.copy(micOn = true, error = null) }
        refresh("Listening…")
    }

    fun onVoiceServiceFailed(message: String) {
        micWanted = false
        fail(message)
    }

    fun stopVoice() {
        val wasOn = mic != null
        micWanted = false
        mic?.stop()
        mic = null
        if (wasOn) session?.send(GeminiProtocol.audioEnd())
        VoiceSessionService.stop(context)
        _level.value = 0f
        _state.update { it.copy(micOn = false) }
        refresh("Microphone off.")
    }

    fun endSession() {
        stopTask("Session ended.")
        stopVoice()
        session?.stop()
        session = null
        player?.release()
        player = null
        pendingText = null
        stopScreen()
        _state.update { it.copy(connection = ConnectionState.Disconnected, error = null) }
        refresh("Session ended.")
    }

    private fun player(): PcmPlayer = player ?: PcmPlayer(
        onLevel = { level -> main.post { _level.value = level; if (!queue.isBusy) setOrb(OrbState.SPEAKING) } },
        onIdle = { main.post { _level.value = 0f; refresh(if (mic != null) "Listening…" else "Ready.") } },
    ).also { player = it }

    private fun onConnection(connection: ConnectionState) {
        _state.update { it.copy(connection = connection) }
        when (connection) {
            ConnectionState.Connected -> {
                _state.update { it.copy(error = null) }
                pendingText?.let { session?.send(GeminiProtocol.text(it)) }
                pendingText = null
                latestFrame = null
                refresh(if (mic != null) "Listening…" else "Connected.")
            }
            is ConnectionState.Reconnecting -> {
                player?.flush()
                refresh("Reconnecting (${connection.attempt})…")
            }
            is ConnectionState.Failed -> {
                queue.stop("The connection was lost.")
                val message = "${connection.kind.title}. ${connection.kind.advice}\n${connection.detail}"
                stopVoice()
                pendingText = null
                fail(message)
            }
            ConnectionState.Connecting -> refresh("Connecting…")
            ConnectionState.Disconnected -> refresh("Disconnected.")
        }
    }

    // ---- input ----

    fun submitText(input: String) {
        val text = input.trim()
        if (text.isEmpty()) return
        _state.update { it.copy(transcript = text, reply = "", error = null) }
        stopLatch = false
        markSpeechEnd(SystemClock.uptimeMillis())
        val command = if (settings.instantCommands) CommandRouter.route(text) else null
        if (command != null && (command !is LocalCommand.Run || AgentAccessibilityService.instance != null)) {
            runLocal(command)
            return
        }
        if (!ensureSession()) return
        player()
        setOrb(OrbState.THINKING)
        refresh("Understanding your request…")
        if (session?.send(GeminiProtocol.text(text)) != true) pendingText = text
    }

    private fun onMicLevel(level: Float) {
        if (player == null || _state.value.orb != OrbState.SPEAKING) _level.value = level
        val now = SystemClock.uptimeMillis()
        when (val event = endpoint.update(level, now)) {
            SpeechEndpoint.Event.Started -> {
                speechStartedAt = now
                firstSeen.remove(Metric.TRANSCRIPT)
                if (_state.value.orb == OrbState.IDLE) setOrb(OrbState.LISTENING)
            }
            is SpeechEndpoint.Event.Ended -> {
                metrics.record(Metric.ENDPOINT, now - event.lastVoiceAt)
                markSpeechEnd(event.lastVoiceAt)
            }
            null -> Unit
        }
    }

    private fun markSpeechEnd(at: Long) {
        speechEndedAt = at
        firstSeen.removeAll(setOf(Metric.FIRST_RESPONSE, Metric.FIRST_TOOL, Metric.FIRST_ACTION))
    }

    private fun sinceSpeech(metric: Metric) {
        val now = SystemClock.uptimeMillis()
        if (speechEndedAt > 0 && now - speechEndedAt < 60_000 && firstSeen.add(metric)) metrics.record(metric, now - speechEndedAt)
    }

    private fun runLocal(command: LocalCommand) {
        when (command) {
            LocalCommand.Stop -> stopTask("Stopped by the user.")
            LocalCommand.Pause -> pauseTask()
            LocalCommand.Resume -> resumeTask()
            is LocalCommand.Run -> {
                val key = command.tool + command.args
                val id = "local-${SystemClock.uptimeMillis()}"
                recentLocal[key] = SystemClock.uptimeMillis() to null
                enqueue(ToolCall(id, command.tool, command.args))
            }
        }
    }

    // ---- server events ----

    private fun onServerEvent(event: ServerEvent) {
        when (event) {
            is ServerEvent.Audio -> {
                sinceSpeech(Metric.FIRST_RESPONSE)
                if (settings.voiceReplies && !(stopLatch && SystemClock.uptimeMillis() - stoppedAt < 1_500)) {
                    player().apply { speed = settings.speed }.play(event.pcm)
                }
            }
            is ServerEvent.InputTranscript -> onTranscript(event.text)
            is ServerEvent.OutputTranscript -> {
                sinceSpeech(Metric.FIRST_RESPONSE)
                if (newTurn) reply = ""
                newTurn = false
                reply = (reply + event.text).takeLast(1500)
                _state.update { it.copy(reply = reply) }
            }
            is ServerEvent.ToolCalls -> {
                sinceSpeech(Metric.FIRST_TOOL)
                routeJob?.cancel()
                event.calls.forEach(::onToolCall)
            }
            is ServerEvent.ToolCancelled -> {
                confirmation?.complete(false)
                queue.cancel(event.ids)
                _state.update { s -> s.copy(timeline = s.timeline.map { if (it.id in event.ids) it.copy(status = TimelineItem.Status.FAILED, detail = "Cancelled") else it }) }
                refresh("Listening…")
            }
            ServerEvent.Interrupted -> {
                player?.flush()
                endTurn()
                refresh("Listening…")
            }
            ServerEvent.TurnComplete -> {
                endTurn()
                if (!queue.isBusy) refresh(if (mic != null) "Listening…" else "Task completed.")
            }
            is ServerEvent.Usage -> _state.update { it.copy(tokens = event.totalTokens) }
            else -> Unit
        }
    }

    private fun endTurn() {
        newTurn = true
        utterance = ""
    }

    private fun onTranscript(piece: String) {
        if (speechStartedAt > 0 && firstSeen.add(Metric.TRANSCRIPT)) metrics.record(Metric.TRANSCRIPT, SystemClock.uptimeMillis() - speechStartedAt)
        // A pause starts a new utterance, so "stop" is recognised even mid-turn.
        val now = SystemClock.uptimeMillis()
        if (now - lastPieceAt > 1_200) utterance = ""
        lastPieceAt = now
        if (utterance.isEmpty()) _state.update { it.copy(reply = "") }
        utterance += piece
        _state.update { it.copy(transcript = utterance.trim()) }
        val command = CommandRouter.route(utterance)
        routeJob?.cancel()
        when {
            // Stop and pause act on the words themselves, before the model answers.
            command == LocalCommand.Stop -> { stopTask("Stopped by voice."); utterance = "" }
            command == LocalCommand.Pause -> pauseTask()
            else -> {
                // A new request after Stop releases the latch.
                if (stopLatch && SystemClock.uptimeMillis() - stoppedAt > 1_500) stopLatch = false
                if (command == LocalCommand.Resume) resumeTask()
                else if (command is LocalCommand.Run && settings.instantCommands && AgentAccessibilityService.instance != null) {
                    // Wait briefly so a longer sentence is not cut into a command.
                    routeJob = scope.launch {
                        delay(600)
                        val key = command.tool + command.args
                        val byModel = SystemClock.uptimeMillis() - (modelRan[key] ?: -10_000L) < 5_000
                        if (!queue.isBusy && !byModel && !recentlyRan(key)) runLocal(command)
                    }
                }
            }
        }
    }

    private fun recentlyRan(key: String) = recentLocal[key]?.let { SystemClock.uptimeMillis() - it.first < 5_000 } == true

    private fun onToolCall(call: ToolCall) {
        if (call.name in Tools.control) {
            val result = when (call.name) {
                "stop_current_task" -> { stopTask("Stopped on request."); ToolResult.ok("Stopped.") }
                "pause_current_task" -> { pauseTask(); ToolResult.ok("Paused.") }
                "resume_current_task" -> { resumeTask(); ToolResult.ok("Resumed.") }
                else -> ToolResult.ok("Status.", queue.status() + ("recent" to log.recent(5).map { "${it.tool}: ${if (it.ok) "ok" else "failed"}" }))
            }
            respond(call, result)
            return
        }
        if (stopLatch) {
            respond(call, ToolResult.fail("The user pressed Stop. Do nothing until they ask for something new."))
            return
        }
        // The local engine may already have run this exact instant command.
        val key = call.name + call.args
        if (recentlyRan(key)) {
            val done = recentLocal.remove(key)?.second
            respond(call, done ?: ToolResult.ok("The phone is already performing this instantly. Do not repeat it."))
            return
        }
        modelRan[key] = SystemClock.uptimeMillis()
        enqueue(call)
    }

    private fun enqueue(call: ToolCall) {
        val item = TimelineItem(call.id, describe(call), "", TimelineItem.Status.QUEUED)
        _state.update { it.copy(timeline = (it.timeline + item).takeLast(12), busy = true, error = null) }
        overlay()?.showStop(true)
        queue.submit(call)
    }

    private suspend fun runCall(call: ToolCall): ToolResult {
        if (settings.confirmEveryAction && call.name !in READ_ONLY) {
            val pkg = AgentAccessibilityService.instance?.snapshot()?.packageName.orEmpty()
            val detail = describe(call) + (call.args["text"]?.let { "\n$it" } ?: "")
            if (!askUser(ConfirmRequest("Run action", pkg, detail, "Confirm-every-action mode is on."))) {
                return ToolResult.fail("The user did not confirm.")
            }
        }
        return executor.execute(call)
    }

    private fun finished(call: ToolCall, result: ToolResult) {
        startedAt.remove(call.id)?.let { metrics.record(Metric.ACTION, SystemClock.uptimeMillis() - it) }
        if (result.ok && call.name !in READ_ONLY) sinceSpeech(Metric.FIRST_ACTION)
        updateItem(call, if (result.ok) TimelineItem.Status.DONE else TimelineItem.Status.FAILED, result.message)
        if (call.name !in READ_ONLY) log.add(call.name, result.ok, if (result.ok) describe(call) else result.message)
        if (call.id.startsWith("local-")) {
            val key = call.name + call.args
            recentLocal[key]?.let { recentLocal[key] = it.first to result }
        } else {
            respond(call, result)
        }
        // The queue clears its running marker before calling back.
        if (!queue.isBusy) {
            overlay()?.showStop(false)
            _state.update { it.copy(busy = false) }
            refresh(if (result.ok) "Task completed." else result.message)
        }
    }

    private fun respond(call: ToolCall, result: ToolResult) {
        session?.send(GeminiProtocol.toolResponse(call, result))
    }

    // ---- control ----

    fun stopTask(reason: String) {
        stopLatch = true
        stoppedAt = SystemClock.uptimeMillis()
        routeJob?.cancel()
        confirmation?.complete(false)
        queue.stop(reason)
        player?.flush()
        pendingText = null
        overlay()?.hideAll()
        _state.update { it.copy(busy = false, confirmation = null) }
        refresh(reason)
    }

    fun pauseTask() {
        queue.pause()
        setOrb(OrbState.PAUSED)
        _state.update { it.copy(status = "Paused. Say resume to continue.") }
    }

    fun resumeTask() {
        queue.resume()
        refresh("Resumed.")
    }

    // ---- confirmation ----

    private suspend fun askUser(request: ConfirmRequest): Boolean {
        val answer = CompletableDeferred<Boolean>()
        confirmation = answer
        _state.update { it.copy(confirmation = request, status = "Waiting for your confirmation…") }
        overlay()?.showConfirmation(request, ::answerConfirmation)
        return try {
            withTimeoutOrNull(30_000) { answer.await() } ?: false
        } finally {
            confirmation = null
            overlay()?.hideConfirmation()
            _state.update { it.copy(confirmation = null) }
        }
    }

    fun answerConfirmation(confirmed: Boolean) {
        confirmation?.complete(confirmed)
    }

    // ---- screen ----

    fun onScreenSharing(service: ScreenCaptureService, on: Boolean) {
        main.post {
            screenService = if (on) service else null
            if (!on) latestFrame = null
            _state.update { it.copy(screenOn = on) }
        }
    }

    fun onScreenError(message: String) {
        main.post { fail(message) }
    }

    /** Called on the capture thread with a new, visibly different frame. */
    fun onFrame(jpeg: ByteArray) {
        main.post {
            if (screenService == null) return@post
            if (isPrivateScreen()) {
                latestFrame = null
                return@post
            }
            latestFrame = jpeg
            session?.send(GeminiProtocol.video(jpeg))
        }
    }

    /** With privacy mode on, password entry and banking screens are never uploaded. */
    private fun isPrivateScreen(): Boolean {
        if (!settings.privacyMode) return false
        val service = AgentAccessibilityService.instance ?: return false
        val root = service.rootInActiveWindow ?: return false
        val pkg = root.packageName?.toString().orEmpty()
        if (pkg == context.packageName) return true
        if (SafetyPolicy.isFinancial(pkg)) return true
        return service.hasPasswordField()
    }

    fun sendLatestFrame(): Boolean {
        val frame = latestFrame ?: return false
        return session?.send(GeminiProtocol.video(frame)) == true
    }

    fun stopScreen() {
        if (screenService != null) context.stopService(Intent(context, ScreenCaptureService::class.java))
    }

    // ---- misc ----

    fun onAccessibilityChanged() {
        main.post { _state.update { it.copy(screenControl = AgentAccessibilityService.instance != null) } }
    }

    fun clearHistory() {
        log.clear()
        metrics.clear()
        utterance = ""
        reply = ""
        _state.update { it.copy(timeline = emptyList(), transcript = "", reply = "", error = null) }
    }

    fun clearConfiguration() {
        endSession()
        settings.clearAll()
    }

    private fun overlay() = AgentAccessibilityService.instance?.overlay

    private fun updateItem(call: ToolCall, status: TimelineItem.Status, detail: String) {
        _state.update { s -> s.copy(timeline = s.timeline.map { if (it.id == call.id) it.copy(status = status, detail = detail) else it }) }
    }

    private fun setOrb(orb: OrbState) {
        _state.update { if (it.orb == orb) it else it.copy(orb = orb) }
    }

    /** Sets the status line and derives the orb from what is actually happening. */
    private fun refresh(status: String) {
        _state.update {
            val orb = when {
                it.error != null -> OrbState.ERROR
                queue.isPaused -> OrbState.PAUSED
                queue.isBusy && it.busy -> OrbState.EXECUTING
                it.connection == ConnectionState.Connecting || it.connection is ConnectionState.Reconnecting -> OrbState.THINKING
                it.micOn -> OrbState.LISTENING
                else -> OrbState.IDLE
            }
            it.copy(status = status, orb = orb)
        }
    }

    private fun fail(message: String) {
        _state.update { it.copy(error = message, status = message.substringBefore('\n'), orb = OrbState.ERROR) }
    }

    private fun describe(call: ToolCall): String = when (call.name) {
        "launch_app" -> "Open ${call.args["app_name"]}"
        "tap_element" -> "Tap ${call.args["element_id"]}"
        "tap_point" -> "Tap a point"
        "scroll_screen" -> "Scroll ${call.args["direction"]}"
        "type_text" -> "Type text"
        "press_back" -> "Go back"
        "press_home" -> "Go home"
        "open_accessible_screen" -> "Open ${call.args["screen"]}"
        "find_visible_element" -> "Find on screen"
        "get_visible_screen_summary" -> "Read the screen"
        "capture_screen_frame" -> "Look at the screen"
        else -> call.name
    }

    private companion object {
        val READ_ONLY = setOf("get_visible_screen_summary", "find_visible_element", "capture_screen_frame")
    }
}
