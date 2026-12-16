package com.sajid.freefall

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognizerIntent
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
    private lateinit var baseUrlField: EditText
    private lateinit var apiKeyField: EditText
    private lateinit var modelField: EditText
    private lateinit var promptField: EditText
    private lateinit var outputView: TextView
    private lateinit var statusView: TextView
    private lateinit var reviewButton: Button
    private lateinit var askButton: Button

    private var screenshotPath: String? = null
    private var pendingActions: List<AgentAction> = emptyList()
    private var receiverRegistered = false

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                ScreenCaptureService.ACTION_SCREEN_CAPTURED -> {
                    screenshotPath = intent.getStringExtra(ScreenCaptureService.EXTRA_SCREEN_PATH)
                    setStatus(if (screenshotPath != null) "Screen ready. It will be shared only with your next AI request." else "Screen capture failed.")
                    appendOutput("Screen captured once. It has not been sent anywhere yet.")
                }
                ScreenCaptureService.ACTION_SCREEN_CAPTURE_FAILED -> {
                    screenshotPath = null
                    setStatus(intent.getStringExtra(ScreenCaptureService.EXTRA_ERROR) ?: "Screen capture failed.")
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildScreen()
        loadSettings()
        registerScreenReceiver()
        setStatus("Ready. Add your AI provider details to begin.")
    }

    private fun buildScreen() {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.rgb(13, 19, 29))
            isFillViewport = true
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(22), dp(18), dp(28))
        }
        scroll.addView(column)
        setContentView(scroll)

        addLabel(column, "SAHI FREEFALL", 25f, true)
        addLabel(column, "Android voice + screen assistant", 14f, false)
        statusView = addLabel(column, "Starting…", 13f, true).apply {
            setTextColor(Color.rgb(125, 211, 252))
            setPadding(0, dp(14), 0, dp(14))
        }

        addLabel(column, "AI PROVIDER", 16f, true)
        baseUrlField = addField(column, "API base URL", "https://api.openai.com/v1")
        modelField = addField(column, "Model", "gpt-4o-mini")
        apiKeyField = addField(column, "API key (stored encrypted on this device)", "")
        apiKeyField.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        addButton(column, "SAVE SETTINGS") { saveSettings() }

        addLabel(column, "PHONE PERMISSIONS", 16f, true)
        addLabel(column, "Screen capture asks Android for permission each time. Screen control requires you to enable the SAHI Freefall Accessibility Service in Android Settings.", 13f, false)
        addButton(column, "ENABLE SCREEN CONTROL") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        addButton(column, "SHARE SCREEN ONCE") { requestScreenCapture() }

        addLabel(column, "TALK TO FREEFALL", 16f, true)
        promptField = EditText(this).apply {
            hint = "Type what you want the assistant to do…"
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
            textSize = 15f
            minLines = 3
            maxLines = 5
            gravity = Gravity.TOP
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = rounded(Color.rgb(31, 42, 58), dp(12))
        }
        column.addView(promptField, matchWidth(dp(112)))
        addButton(column, "VOICE INPUT") { requestVoiceInput() }
        askButton = addButton(column, "ASK AI") { askAssistant() }

        addLabel(column, "ASSISTANT", 16f, true)
        outputView = addLabel(column, "Your conversation and action previews will appear here.", 14f, false).apply {
            setTextColor(Color.rgb(225, 232, 240))
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = rounded(Color.rgb(24, 33, 47), dp(12))
            minHeight = dp(120)
        }

        reviewButton = addButton(column, "REVIEW & RUN APPROVED ACTIONS") { runApprovedActions() }
        reviewButton.visibility = View.GONE
        addButton(column, "STOP ACTIONS") { stopActions() }

        addLabel(column, "Important: AI actions are only suggestions until you review and approve them. Keep sensitive screens and private information out of shared screenshots.", 12f, false)
    }

    private fun addLabel(parent: LinearLayout, text: String, size: Float, bold: Boolean): TextView {
        val view = TextView(this).apply {
            this.text = text
            textSize = size
            setTextColor(if (bold) Color.WHITE else Color.rgb(184, 197, 213))
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(0, dp(8), 0, dp(6))
        }
        parent.addView(view, matchWidth(ViewGroup.LayoutParams.WRAP_CONTENT))
        return view
    }

    private fun addField(parent: LinearLayout, hintText: String, defaultText: String): EditText {
        val field = EditText(this).apply {
            hint = hintText
            setText(defaultText)
            setTextColor(Color.WHITE)
            setHintTextColor(Color.GRAY)
            textSize = 14f
            isSingleLine = true
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = rounded(Color.rgb(31, 42, 58), dp(10))
        }
        val params = matchWidth(dp(52)).apply { bottomMargin = dp(8) }
        parent.addView(field, params)
        return field
    }

    private fun addButton(parent: LinearLayout, label: String, click: () -> Unit): Button {
        val button = Button(this).apply {
            text = label
            textSize = 13f
            setTextColor(Color.WHITE)
            isAllCaps = false
            background = rounded(Color.rgb(34, 105, 170), dp(12))
            setOnClickListener { click() }
        }
        val params = matchWidth(dp(52)).apply {
            topMargin = dp(5)
            bottomMargin = dp(5)
        }
        parent.addView(button, params)
        return button
    }

    private fun matchWidth(height: Int): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height)

    private fun rounded(color: Int, radius: Int): android.graphics.drawable.GradientDrawable =
        android.graphics.drawable.GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius.toFloat()
        }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun loadSettings() {
        val prefs = getSharedPreferences("sahi_freefall_settings", MODE_PRIVATE)
        baseUrlField.setText(prefs.getString("base_url", "https://api.openai.com/v1"))
        modelField.setText(prefs.getString("model", "gpt-4o-mini"))
        apiKeyField.setText(EncryptedSecretStore.load(this))
    }

    private fun saveSettings() {
        val baseUrl = baseUrlField.text.toString().trim()
        val model = modelField.text.toString().trim()
        if (baseUrl.isBlank() || model.isBlank()) {
            Toast.makeText(this, "API URL aur model name fill karo.", Toast.LENGTH_LONG).show()
            return
        }
        getSharedPreferences("sahi_freefall_settings", MODE_PRIVATE).edit()
            .putString("base_url", baseUrl)
            .putString("model", model)
            .apply()
        EncryptedSecretStore.save(this, apiKeyField.text.toString().trim())
        Toast.makeText(this, "Settings saved. API key is encrypted on this device.", Toast.LENGTH_LONG).show()
    }

    private fun registerScreenReceiver() {
        val filter = IntentFilter().apply {
            addAction(ScreenCaptureService.ACTION_SCREEN_CAPTURED)
            addAction(ScreenCaptureService.ACTION_SCREEN_CAPTURE_FAILED)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(screenReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(screenReceiver, filter)
        }
        receiverRegistered = true
    }

    private fun requestScreenCapture() {
        try {
            val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            startActivityForResult(manager.createScreenCaptureIntent(), REQUEST_SCREEN)
            setStatus("Android screen-sharing permission is waiting for your choice.")
        } catch (error: Exception) {
            setStatus(error.message ?: "Could not request screen capture.")
        }
    }

    private fun requestVoiceInput() {
        try {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak your request")
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            startActivityForResult(intent, REQUEST_VOICE)
        } catch (_: Exception) {
            Toast.makeText(this, "Phone par speech recognition service available nahi hai.", Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Uses activity result APIs for broad Android compatibility.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        when (requestCode) {
            REQUEST_SCREEN -> {
                if (resultCode == RESULT_OK && data != null) {
                    val serviceIntent = Intent(this, ScreenCaptureService::class.java).apply {
                        putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, resultCode)
                        putExtra(ScreenCaptureService.EXTRA_RESULT_DATA, data)
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(serviceIntent)
                    else startService(serviceIntent)
                    setStatus("Screen sharing started for one capture.")
                } else {
                    setStatus("Screen sharing was cancelled.")
                }
            }
            REQUEST_VOICE -> {
                val spoken = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
                if (!spoken.isNullOrBlank()) {
                    promptField.setText(spoken)
                    setStatus("Voice request ready. Tap ASK AI when ready.")
                }
            }
        }
    }

    private fun askAssistant() {
        val prompt = promptField.text.toString().trim()
        if (prompt.isBlank()) {
            Toast.makeText(this, "Pehle apna request type ya voice input karo.", Toast.LENGTH_LONG).show()
            return
        }
        saveSettings()
        val baseUrl = baseUrlField.text.toString().trim()
        val apiKey = EncryptedSecretStore.load(this)
        val model = modelField.text.toString().trim()
        val imagePath = screenshotPath
        screenshotPath = null
        askButton.isEnabled = false
        setStatus("AI request bheji ja rahi hai…")
        appendOutput("\nYou: $prompt")

        worker.execute {
            try {
                val bitmap = imagePath?.let { BitmapFactory.decodeFile(it) }
                val reply = AgentEngine.ask(baseUrl, apiKey, model, prompt, bitmap)
                bitmap?.recycle()
                runOnUiThread {
                    appendOutput("\nSAHI: ${reply.message}")
                    pendingActions = reply.actions
                    if (pendingActions.isNotEmpty()) {
                        appendOutput("\n\nProposed actions (not run yet):")
                        pendingActions.forEachIndexed { index, action ->
                            appendOutput("\n${index + 1}. ${describeAction(action)}")
                        }
                        reviewButton.visibility = View.VISIBLE
                        setStatus("Plan ready. Review the actions before running them.")
                    } else {
                        reviewButton.visibility = View.GONE
                        setStatus("Answer received. No screen actions were proposed.")
                    }
                    askButton.isEnabled = true
                }
            } catch (error: Exception) {
                runOnUiThread {
                    appendOutput("\nError: ${error.message ?: "AI request failed."}")
                    setStatus("Request failed. Check provider URL, model, key and internet.")
                    askButton.isEnabled = true
                }
            } finally {
                if (imagePath != null) {
                    try { java.io.File(imagePath).delete() } catch (_: Exception) {}
                }
            }
        }
    }

    private fun describeAction(action: AgentAction): String = when (action.type) {
        "tap" -> "Tap at x=${action.x}, y=${action.y}"
        "scroll" -> "Scroll ${action.direction}"
        "type" -> "Type text: ${action.text}"
        "back" -> "Press Android Back"
        else -> "Unsupported action"
    }

    private fun runApprovedActions() {
        if (pendingActions.isEmpty()) return
        val service = AgentAccessibilityService.instance
        if (service == null) {
            Toast.makeText(this, "Pehle Accessibility Settings mein SAHI Freefall enable karo.", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            return
        }
        val approved = pendingActions.toList()
        pendingActions = emptyList()
        reviewButton.visibility = View.GONE
        service.runApprovedActions(approved)
        setStatus("Approved plan is running. STOP ACTIONS can cancel remaining steps.")
        appendOutput("\nYou approved the plan. Running ${approved.size} action(s).")
    }

    private fun stopActions() {
        AgentAccessibilityService.instance?.stopApprovedActions()
        pendingActions = emptyList()
        reviewButton.visibility = View.GONE
        setStatus("Stop requested. Remaining approved actions were cancelled.")
        appendOutput("\nSTOP: remaining actions cancelled.")
    }

    private fun appendOutput(text: String) {
        outputView.append(text)
        if (outputView.text.length > 9_000) {
            outputView.text = outputView.text.takeLast(7_000)
        }
    }

    private fun setStatus(message: String) {
        if (::statusView.isInitialized) statusView.text = "STATUS  •  $message"
    }

    override fun onDestroy() {
        if (receiverRegistered) {
            try { unregisterReceiver(screenReceiver) } catch (_: Exception) {}
        }
        worker.shutdownNow()
        super.onDestroy()
    }

    companion object {
        private const val REQUEST_SCREEN = 8011
        private const val REQUEST_VOICE = 8012
    }
}
