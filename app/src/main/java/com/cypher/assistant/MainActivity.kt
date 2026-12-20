package com.cypher.assistant

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.text.InputType
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : Activity(), TextToSpeech.OnInitListener {

    private val cyan = Color.parseColor("#00CFFF")
    private val bg = Color.parseColor("#030913")
    private val panel = Color.parseColor("#0A2A44")

    private lateinit var vault: Vault
    private lateinit var phone: PhoneController
    private val gemini = GeminiClient()
    private val executor = Executors.newSingleThreadExecutor()

    private lateinit var core: CoreView
    private lateinit var logView: TextView
    private lateinit var scroll: ScrollView
    private lateinit var input: EditText

    private var tts: TextToSpeech? = null
    private var recognizer: SpeechRecognizer? = null
    private var listening = false

    @Volatile
    private var busy = false

    private val history = mutableListOf<ChatMessage>()
    private val entries = mutableListOf<Pair<String, String>>()

    // ---------- lifecycle ----------

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        vault = Vault(this)
        phone = PhoneController(this)

        buildUi()
        tts = TextToSpeech(this, this)

        addEntry("CYPHER", "Online. At your service, Boss.")
    }

    override fun onDestroy() {
        super.onDestroy()
        gemini.cancel()
        executor.shutdownNow()
        recognizer?.destroy()
        tts?.stop()
        tts?.shutdown()
    }

    override fun onInit(status: Int) {
        val engine = tts ?: return
        if (status != TextToSpeech.SUCCESS) return

        engine.language = Locale.UK
        engine.setPitch(0.85f)
        engine.setSpeechRate(0.95f)

        runCatching {
            engine.voices
                ?.firstOrNull {
                    it.locale == Locale.UK &&
                        it.name.contains("male", true) &&
                        !it.name.contains("female", true)
                }
                ?.let { engine.voice = it }
        }

        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                runOnUiThread { core.state = CoreView.State.SPEAKING }
            }

            override fun onDone(utteranceId: String?) {
                runOnUiThread { core.state = CoreView.State.IDLE }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                runOnUiThread { core.state = CoreView.State.IDLE }
            }
        })
    }

    // ---------- UI ----------

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
            fitsSystemWindows = true
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val title = TextView(this).apply {
            text = "C Y P H E R"
            setTextColor(cyan)
            textSize = 20f
        }
        top.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val gear = TextView(this).apply {
            text = "⚙"
            setTextColor(cyan)
            textSize = 24f
            setPadding(dp(12), dp(4), dp(4), dp(4))
            setOnClickListener { showSettings() }
        }
        top.addView(gear)
        root.addView(top)

        core = CoreView(this)
        root.addView(
            core,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(190))
        )

        logView = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 16f
            setLineSpacing(0f, 1.15f)
            setPadding(dp(4), dp(4), dp(4), dp(4))
            setTextIsSelectable(true)
        }
        scroll = ScrollView(this).apply { addView(logView) }
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, 0)
        }

        input = EditText(this).apply {
            hint = "Talk to CYPHER..."
            setHintTextColor(Color.parseColor("#557799"))
            setTextColor(Color.WHITE)
            setBackgroundColor(panel)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            imeOptions = EditorInfo.IME_ACTION_SEND
            maxLines = 4
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEND) {
                    submit()
                    true
                } else false
            }
        }
        bar.addView(input, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val mic = barButton("🎤") { toggleListening() }
        val send = barButton("➤") { submit() }
        bar.addView(mic)
        bar.addView(send)
        root.addView(bar)

        setContentView(root)
    }

    private fun barButton(label: String, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = label
            textSize = 22f
            setTextColor(cyan)
            gravity = Gravity.CENTER
            setBackgroundColor(panel)
            val lp = LinearLayout.LayoutParams(dp(48), dp(48))
            lp.leftMargin = dp(6)
            layoutParams = lp
            setOnClickListener { onClick() }
        }

    private fun render() {
        val out = SpannableStringBuilder()
        entries.forEachIndexed { index, (who, text) ->
            if (index > 0) out.append("\n\n")
            val start = out.length
            out.append(who).append(":")
            out.setSpan(
                ForegroundColorSpan(if (who == "CYPHER") cyan else Color.parseColor("#9FB4C7")),
                start,
                out.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            out.append(" ").append(text)
        }
        logView.text = out
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun addEntry(who: String, text: String) {
        entries.add(who to text)
        render()
    }

    private fun updateLast(text: String) {
        if (entries.isEmpty()) return
        val last = entries.size - 1
        entries[last] = entries[last].first to text
        render()
    }

    // ---------- settings ----------

    private fun setting(name: String, default: String): String =
        runCatching { vault.get(name, default) }.getOrDefault(default)

    private fun showSettings() {
        val pad = dp(16)
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, 0)
        }

        val hasKey = setting("api_key", "").isNotBlank()
        val keyField = EditText(this).apply {
            hint = if (hasKey) "API key saved (leave blank to keep)" else "Gemini API key"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val modelField = EditText(this).apply {
            hint = "Model"
            setText(setting("model", "gemini-2.5-flash"))
            inputType = InputType.TYPE_CLASS_TEXT
        }

        val languages = arrayOf("English", "Amharic")
        val languageSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity,
                android.R.layout.simple_spinner_dropdown_item,
                languages
            )
            setSelection(languages.indexOf(setting("language", "English")).coerceAtLeast(0))
        }

        val lengths = arrayOf("Short", "Normal", "Detailed")
        val lengthSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity,
                android.R.layout.simple_spinner_dropdown_item,
                lengths
            )
            setSelection(lengths.indexOf(setting("length", "Short")).coerceAtLeast(0))
        }

        val searchBox = CheckBox(this).apply {
            text = "Use Google Search for current info"
            isChecked = setting("search", "false") == "true"
        }

        form.addView(keyField)
        form.addView(modelField)
        form.addView(TextView(this).apply { text = "Language" })
        form.addView(languageSpinner)
        form.addView(TextView(this).apply { text = "Answer length" })
        form.addView(lengthSpinner)
        form.addView(searchBox)

        AlertDialog.Builder(this)
            .setTitle("CYPHER settings")
            .setView(ScrollView(this).apply { addView(form) })
            .setPositiveButton("Save") { _, _ ->
                runCatching {
                    val newKey = keyField.text.toString().trim()
                    if (newKey.isNotEmpty()) vault.put("api_key", newKey)
                    val model = modelField.text.toString().trim().ifEmpty { "gemini-2.5-flash" }
                    vault.put("model", model)
                    vault.put("language", languages[languageSpinner.selectedItemPosition])
                    vault.put("length", lengths[lengthSpinner.selectedItemPosition])
                    vault.put("search", searchBox.isChecked.toString())
                }.onSuccess {
                    Toast.makeText(this, "Saved, Boss.", Toast.LENGTH_SHORT).show()
                }.onFailure {
                    Toast.makeText(this, "Could not save settings.", Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // ---------- conversation ----------

    private fun submit() {
        val text = input.text.toString().trim()
        if (text.isEmpty()) return
        input.setText("")
        process(text)
    }

    private fun process(text: String) {
        if (busy) {
            Toast.makeText(this, "One moment, Boss.", Toast.LENGTH_SHORT).show()
            return
        }

        tts?.stop()
        addEntry("Boss", text)

        val local = Calculator.evaluate(text) ?: phone.handle(text)
        if (local != null) {
            addEntry("CYPHER", local)
            speak(local)
            return
        }

        val apiKey = setting("api_key", "")
        if (apiKey.isBlank()) {
            val msg = "I need your Gemini API key first, Boss. Tap the gear icon to add it."
            addEntry("CYPHER", msg)
            speak(msg)
            return
        }

        busy = true
        core.state = CoreView.State.THINKING
        addEntry("CYPHER", "…")

        val model = setting("model", "gemini-2.5-flash")
        val language = setting("language", "English")
        val length = setting("length", "Short")
        val search = setting("search", "false") == "true"

        executor.execute {
            history.add(ChatMessage("user", text))
            while (history.size > 20) history.removeAt(0)
            while (history.isNotEmpty() && history[0].role != "user") history.removeAt(0)

            try {
                val reply = gemini.generate(
                    apiKey, model, history.toList(), language, length, search
                ) { partial -> runOnUiThread { updateLast(partial) } }

                history.add(ChatMessage("model", reply))

                runOnUiThread {
                    updateLast(reply)
                    busy = false
                    speak(reply)
                }
            } catch (e: Exception) {
                history.removeAt(history.size - 1)
                val msg = "Boss, " + (e.message ?: "something went wrong.")
                runOnUiThread {
                    updateLast(msg)
                    core.state = CoreView.State.IDLE
                    busy = false
                }
            }
        }
    }

    private fun speak(text: String) {
        val clean = text.substringBefore("\n\nSources:")
            .replace(Regex("[*#`_]"), "")
            .take(1500)

        val engine = tts
        if (engine == null || clean.isBlank()) {
            core.state = CoreView.State.IDLE
            return
        }
        engine.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "cypher")
    }

    // ---------- voice input ----------

    private fun toggleListening() {
        if (listening) {
            recognizer?.stopListening()
            return
        }

        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
            return
        }

        startListening()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 1 && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            startListening()
        } else if (requestCode == 1) {
            Toast.makeText(this, "Microphone permission is needed for voice.", Toast.LENGTH_LONG).show()
        }
    }

    private fun startListening() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            Toast.makeText(
                this,
                "No speech recognition service found. Install or enable Google voice typing.",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        tts?.stop()

        if (recognizer == null) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        listening = true
                        core.state = CoreView.State.LISTENING
                    }

                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {}
                    override fun onEvent(eventType: Int, params: Bundle?) {}

                    override fun onPartialResults(partialResults: Bundle?) {
                        val text = partialResults
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull() ?: return
                        input.setText(text)
                        input.setSelection(text.length)
                    }

                    override fun onResults(results: Bundle?) {
                        listening = false
                        core.state = CoreView.State.IDLE
                        val text = results
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                        input.setText("")
                        if (!text.isNullOrBlank()) process(text)
                    }

                    override fun onError(error: Int) {
                        listening = false
                        core.state = CoreView.State.IDLE
                        if (error != SpeechRecognizer.ERROR_NO_MATCH &&
                            error != SpeechRecognizer.ERROR_SPEECH_TIMEOUT
                        ) {
                            Toast.makeText(
                                this@MainActivity,
                                "Voice input error ($error).",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                })
            }
        }

        val tag = if (setting("language", "English") == "Amharic") "am-ET" else "en-US"
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
            )
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        }
        recognizer?.startListening(intent)
    }
}
