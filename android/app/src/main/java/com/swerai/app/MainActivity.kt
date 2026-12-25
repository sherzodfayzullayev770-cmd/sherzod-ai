package com.swerai.app

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Geocoder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.telephony.SmsManager
import android.text.Editable
import android.text.TextWatcher
import android.util.Log
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.ai.client.generativeai.GenerativeModel
import com.google.ai.client.generativeai.type.content
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.abs


class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private val tag = "SWER_AI"

    private lateinit var micButton: ImageButton
    private lateinit var statusText: TextView
    private lateinit var responseText: TextView
    private lateinit var inputField: android.widget.EditText
    private lateinit var sendButton: ImageButton
    private lateinit var settingsButton: ImageButton
    private lateinit var debugButton: ImageButton
    private lateinit var debugLogText: TextView
    private lateinit var debugScrollView: android.widget.ScrollView
    private lateinit var waveView: WaveView

    private var speechRecognizer: SpeechRecognizer? = null
    private var isListening = false
    private var isSpeaking = false
    private var continuousMode = false
    private var lastSpokenText: String? = null
    private var lastCopiedText: String? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val ttsExecutor = Executors.newSingleThreadExecutor()
    private var ttsEngine: TextToSpeech? = null
    private var ttsReady = false
    private var pendingPhoneSpeak: String? = null
    private var wakeWordService: WakeWordService? = null
    private var pendingCommand: CommandRouter.CommandAction? = null
    private var pendingPermissionCallback: (() -> Unit)? = null
    private var continuousJob: ((String) -> Unit)? = null
    private var continuousActive = false

    private val requestPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            pendingPermissionCallback?.invoke()
            pendingPermissionCallback = null
        }

    private val requestMultiplePermissionsLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
            pendingPermissionCallback?.invoke()
            pendingPermissionCallback = null
        }

    private val pickContactLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                result.data?.data?.let { uri ->
                    val cursor = contentResolver.query(uri, null, null, null, null)
                    cursor?.use {
                        if (it.moveToFirst()) {
                            val nameIndex = it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                            val numberIndex = it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                            val name = if (nameIndex >= 0) it.getString(nameIndex) else null
                            val number = if (numberIndex >= 0) it.getString(numberIndex) else null
                            if (number != null) {
                                makeCall(number, name)
                            }
                        }
                    }
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        micButton = findViewById(R.id.micButton)
        statusText = findViewById(R.id.statusText)
        responseText = findViewById(R.id.responseText)
        inputField = findViewById(R.id.inputField)
        sendButton = findViewById(R.id.sendButton)
        settingsButton = findViewById(R.id.settingsButton)
        debugButton = findViewById(R.id.debugButton)
        debugLogText = findViewById(R.id.debugLogText)
        debugScrollView = findViewById(R.id.debugScrollView)
        waveView = findViewById(R.id.waveView)

        settingsButton.setOnClickListener { openSettings() }
        debugButton.setOnClickListener { toggleDebug() }
        sendButton.setOnClickListener { sendText() }
        micButton.setOnClickListener { toggleListening() }
        micButton.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_DOWN) {
                startListening()
                true
            } else if (event.action == MotionEvent.ACTION_UP || event.action == MotionEvent.ACTION_CANCEL) {
                stopListening()
                true
            } else {
                false
            }
        }

        inputField.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                sendButton.isEnabled = !s.isNullOrBlank()
            }
        })

        initSpeechRecognizer()
        initTts()
        checkAndRequestPermissions()
        if (Prefs.isWakeWordEnabled(this)) {
            WakeWordService.start(this)
        }
        continuousMode = Prefs.isContinuousConversationEnabled(this)
        continuousActive = continuousMode
        if (continuousMode) {
            startListening()
        }
        intent?.let { handleIntent(it) }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        intent?.let { handleIntent(it) }
    }

    private fun handleIntent(intent: Intent) {
        if (intent.getBooleanExtra(WakeWordService.EXTRA_WAKE, false)) {
            statusText.text = "Uyg'ondim"
            startListening()
        }
    }

    private fun openSettings() {
        startActivity(Intent(this, SettingsActivity::class.java))
    }

    private fun toggleDebug() {
        if (debugScrollView.visibility == View.VISIBLE) {
            debugScrollView.visibility = View.GONE
        } else {
            debugScrollView.visibility = View.VISIBLE
        }
    }

    private fun logDebug(msg: String) {
        Log.d(tag, msg)
        mainHandler.post {
            debugLogText.append("$msg\n")
            debugScrollView.post { debugScrollView.fullScroll(View.FOCUS_DOWN) }
        }
    }

    private fun sendText() {
        val text = inputField.text.toString().trim()
        if (text.isEmpty()) return
        inputField.setText("")
        hideKeyboard()
        processUserText(text)
    }

    private fun processUserText(text: String) {
        logDebug("User: $text")
        statusText.text = "O'ylayapman..."
        waveView.setState(WaveView.State.THINKING)
        val action = CommandRouter.parse(text)
        if (action != null) {
            runCommand(action)
            return
        }
        AiService.generateReply(this, text) { reply ->
            mainHandler.post {
                responseText.text = reply
                speak(reply)
                if (continuousMode) {
                    mainHandler.postDelayed({ startListening() }, 1500)
                }
            }
        }
    }

    private fun runCommand(action: CommandRouter.CommandAction) {
        when (action) {
            is CommandRouter.CommandAction.CallContact -> {
                val contact = ContactHelper.findContact(this, action.name)
                if (contact == null) {
                    val msg = "Kontakt topilmadi: ${action.name}"
                    responseText.text = msg
                    speak(msg)
                    return
                }
                makeCall(contact.number, contact.name)
            }
            is CommandRouter.CommandAction.SendSms -> {
                val contact = ContactHelper.findContact(this, action.name)
                if (contact == null) {
                    val msg = "Kontakt topilmadi: ${action.name}"
                    responseText.text = msg
                    speak(msg)
                    return
                }
                sendSms(contact.number, action.message)
            }
            is CommandRouter.CommandAction.SendWhatsApp -> {
                val contact = ContactHelper.findContact(this, action.name)
                if (contact == null) {
                    val msg = "Kontakt topilmadi: ${action.name}"
                    responseText.text = msg
                    speak(msg)
                    return
                }
                sendWhatsApp(contact.number, action.message)
            }
            is CommandRouter.CommandAction.SetReminder -> {
                setReminder(action.text)
            }
            is CommandRouter.CommandAction.SetAlarm -> {
                setAlarm(action.hour, action.minute)
            }
            is CommandRouter.CommandAction.OpenApp -> {
                openApp(action.packageName)
            }
            is CommandRouter.CommandAction.PlayMusic -> {
                playMusic(action.query)
            }
            is CommandRouter.CommandAction.GetTime -> {
                val time = java.text.SimpleDateFormat("HH:mm", Locale.getDefault()).format(java.util.Date())
                val msg = "Hozirgi vaqt: $time"
                responseText.text = msg
                speak(msg)
            }
            is CommandRouter.CommandAction.GetWeather -> {
                getWeather()
            }
            is CommandRouter.CommandAction.WebSearch -> {
                webSearch(action.query)
            }
            is CommandRouter.CommandAction.ReadScreen -> {
                readScreen()
            }
            is CommandRouter.CommandAction.ExplainScreen -> {
                explainScreen()
            }
            is CommandRouter.CommandAction.StopListening -> {
                continuousActive = false
                continuousMode = false
                stopListening()
                val msg = "To'xtadim"
                responseText.text = msg
                speak(msg)
            }
            is CommandRouter.CommandAction.Unknown -> {
                val msg = action.message
                responseText.text = msg
                speak(msg)
            }
        }
    }

    private fun makeCall(number: String, name: String?) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
            requestPermission(Manifest.permission.CALL_PHONE) {
                makeCall(number, name)
            }
            return
        }
        try {
            val intent = Intent(Intent.ACTION_CALL, Uri.parse("tel:$number"))
            startActivity(intent)
            val msg = "${name ?: number} ga qo'ng'iroq qilinmoqda"
            responseText.text = msg
            speak(msg)
        } catch (e: Exception) {
            val msg = "Qo'ng'iroq qilib bo'lmadi: ${e.message}"
            responseText.text = msg
            speak(msg)
        }
    }

    private fun sendSms(number: String, message: String) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
            requestPermission(Manifest.permission.SEND_SMS) {
                sendSms(number, message)
            }
            return
        }
        try {
            val smsManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                getSystemService(SmsManager::class.java)
            } else {
                SmsManager.getDefault()
            }
            smsManager.sendTextMessage(number, null, message, null, null)
            val msg = "SMS yuborildi"
            responseText.text = msg
            speak(msg)
        } catch (e: Exception) {
            val msg = "SMS yuborib bo'lmadi: ${e.message}"
            responseText.text = msg
            speak(msg)
        }
    }

    private fun sendWhatsApp(number: String, message: String) {
        try {
            val uri = Uri.parse("https://wa.me/$number?text=${URLEncoder.encode(message, "UTF-8")}")
            val intent = Intent(Intent.ACTION_VIEW, uri)
            intent.setPackage("com.whatsapp")
            startActivity(intent)
            val msg = "WhatsApp ochildi"
            responseText.text = msg
            speak(msg)
        } catch (e: Exception) {
            val msg = "WhatsApp ochib bo'lmadi: ${e.message}"
            responseText.text = msg
            speak(msg)
        }
    }

    private fun setReminder(text: String) {
        try {
            val intent = Intent(Intent.ACTION_INSERT).apply {
                data = CalendarContract.Events.CONTENT_URI
                putExtra(CalendarContract.Events.TITLE, text)
            }
            startActivity(intent)
            val msg = "Eslatma qo'shildi"
            responseText.text = msg
            speak(msg)
        } catch (e: Exception) {
            val msg = "Eslatma qo'shib bo'lmadi: ${e.message}"
            responseText.text = msg
            speak(msg)
        }
    }

    private fun setAlarm(hour: Int, minute: Int) {
        try {
            val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                putExtra(AlarmClock.EXTRA_HOUR, hour)
                putExtra(AlarmClock.EXTRA_MINUTES, minute)
                putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            }
            startActivity(intent)
            val msg = "Budilnik sozlandi: $hour:$minute"
            responseText.text = msg
            speak(msg)
        } catch (e: Exception) {
            val msg = "Budilnik sozlab bo'lmadi: ${e.message}"
            responseText.text = msg
            speak(msg)
        }
    }

    private fun openApp(packageName: String) {
        try {
            val intent = packageManager.getLaunchIntentForPackage(packageName)
            if (intent != null) {
                startActivity(intent)
                val msg = "Ilova ochildi"
                responseText.text = msg
                speak(msg)
            } else {
                val msg = "Ilova topilmadi"
                responseText.text = msg
                speak(msg)
            }
        } catch (e: Exception) {
            val msg = "Ilovani ochib bo'lmadi: ${e.message}"
            responseText.text = msg
            speak(msg)
        }
    }

    private fun playMusic(query: String) {
        try {
            val intent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
                putExtra(MediaStore.EXTRA_MEDIA_FOCUS, MediaStore.Audio.Artists.ENTRY_CONTENT_TYPE)
                putExtra(MediaStore.EXTRA_MEDIA_ARTIST, query)
            }
            startActivity(intent)
            val msg = "Musiqa qidirilmoqda: $query"
            responseText.text = msg
            speak(msg)
        } catch (e: Exception) {
            val msg = "Musiqa ochib bo'lmadi: ${e.message}"
            responseText.text = msg
            speak(msg)
        }
    }

    private fun getWeather() {
        try {
            val uri = Uri.parse("https://www.google.com/search?q=ob-havo")
            val intent = Intent(Intent.ACTION_VIEW, uri)
            startActivity(intent)
            val msg = "Ob-havo qidirilmoqda"
            responseText.text = msg
            speak(msg)
        } catch (e: Exception) {
            val msg = "Ob-havo ochib bo'lmadi: ${e.message}"
            responseText.text = msg
            speak(msg)
        }
    }

    private fun webSearch(query: String) {
        try {
            val uri = Uri.parse("https://www.google.com/search?q=${URLEncoder.encode(query, "UTF-8")}")
            val intent = Intent(Intent.ACTION_VIEW, uri)
            startActivity(intent)
            val msg = "Qidiruv: $query"
            responseText.text = msg
            speak(msg)
        } catch (e: Exception) {
            val msg = "Qidiruv ochib bo'lmadi: ${e.message}"
            responseText.text = msg
            speak(msg)
        }
    }

    private fun readScreen() {
        val text = SwerAccessibilityService.lastScreenText
        if (text.isNullOrBlank()) {
            val msg = "Ekrandagi matn topilmadi"
            responseText.text = msg
            speak(msg)
            return
        }
        responseText.text = text
        speak(text)
    }

    private fun explainScreen() {
        val text = SwerAccessibilityService.lastScreenText
        if (text.isNullOrBlank()) {
            val msg = "Ekrandagi matn topilmadi"
            responseText.text = msg
            speak(msg)
            return
        }
        AiService.generateReply(this, "Quyidagi matnni o'zbekcha tushuntir: $text") { reply ->
            mainHandler.post {
                responseText.text = reply
                speak(reply)
            }
        }
    }

    private fun requestPermission(permission: String, callback: () -> Unit) {
        if (ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED) {
            callback()
            return
        }
        pendingPermissionCallback = callback
        ActivityCompat.requestPermissions(this, arrayOf(permission), 0)
    }

    private fun checkAndRequestPermissions() {
        val permissions = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            permissions.add(Manifest.permission.RECORD_AUDIO)
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
            permissions.add(Manifest.permission.CALL_PHONE)
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
            permissions.add(Manifest.permission.SEND_SMS)
        }
        if (permissions.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, permissions.toTypedArray(), 0)
        }
    }

    private fun initSpeechRecognizer() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            logDebug("SpeechRecognizer not available")
            return
        }
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this)
        speechRecognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                logDebug("Ready for speech")
                statusText.text = "Tinglayapman..."
                waveView.setState(WaveView.State.LISTENING)
            }
            override fun onBeginningOfSpeech() {
                logDebug("Beginning of speech")
            }
            override fun onRmsChanged(rmsdB: Float) {
                waveView.setAmplitude(rmsdB)
            }
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {
                logDebug("End of speech")
                isListening = false
                waveView.setState(WaveView.State.IDLE)
            }
            override fun onError(error: Int) {
                logDebug("Speech error: $error")
                isListening = false
                waveView.setState(WaveView.State.IDLE)
                if (continuousMode && continuousActive) {
                    mainHandler.postDelayed({ startListening() }, 1000)
                }
            }
            override fun onResults(results: Bundle?) {
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val text = matches?.firstOrNull()
                logDebug("Results: $text")
                if (!text.isNullOrBlank()) {
                    processUserText(text)
                } else {
                    if (continuousMode && continuousActive) {
                        mainHandler.postDelayed({ startListening() }, 1000)
                    }
                }
            }
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
    }

    private fun startListening() {
        if (isListening) return
        if (speechRecognizer == null) {
            initSpeechRecognizer()
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "uz-UZ")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        try {
            speechRecognizer?.startListening(intent)
            isListening = true
            statusText.text = "Tinglayapman..."
            waveView.setState(WaveView.State.LISTENING)
        } catch (e: Exception) {
            logDebug("Start listening error: ${e.message}")
        }
    }

    private fun stopListening() {
        if (!isListening) return
        try {
            speechRecognizer?.stopListening()
        } catch (e: Exception) {
            logDebug("Stop listening error: ${e.message}")
        }
        isListening = false
        waveView.setState(WaveView.State.IDLE)
    }

    private fun toggleListening() {
        if (isListening) {
            stopListening()
        } else {
            startListening()
        }
    }

    private fun initTts() {
        ttsEngine = TextToSpeech(this, this)
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            ttsReady = true
            val engine = ttsEngine
            if (engine != null) {
                configurePhoneVoice(engine)
            }
            pendingPhoneSpeak?.let {
                speakPhone(it)
                pendingPhoneSpeak = null
            }
        }
    }

    private fun configurePhoneVoice(engine: TextToSpeech) {
        try {
            val uzUz = Locale.forLanguageTag("uz-UZ")
            val uz = Locale.forLanguageTag("uz")
            val bestUz = engine.voices.orEmpty()
                .filter { it.locale.language.equals("uz", ignoreCase = true) }
                .sortedByDescending { voice ->
                    (if (voice.locale == uzUz) 2 else 1) +
                        (if (!voice.isNetworkConnectionRequired) 1 else 0)
                }
                .firstOrNull()
            val selected = bestUz != null && engine.setVoice(bestUz) == TextToSpeech.SUCCESS
            if (!selected) {
                engine.language = when {
                    engine.isLanguageAvailable(uzUz) >= TextToSpeech.LANG_AVAILABLE -> uzUz
                    engine.isLanguageAvailable(uz) >= TextToSpeech.LANG_AVAILABLE -> uz
                    else -> Locale.getDefault()
                }
            }
        } catch (_: Exception) {
            try {
                engine.language = Locale.getDefault()
            } catch (_: Exception) {
                // Ignore.
            }
        }
        engine.setSpeechRate(0.95f)
        engine.setPitch(1.0f)
    }

    private fun speak(text: String) {
        lastSpokenText = text
        if (Prefs.getVoiceMode(this) == Prefs.VOICE_PHONE) {
            speakPhone(text)
        } else {
            speakGemini(text)
        }
    }

    private fun speakPhone(text: String) {
        val engine = ttsEngine
        if (engine == null || !ttsReady) {
            pendingPhoneSpeak = text
            return
        }
        try {
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "swer-ai-" + System.nanoTime())
            isSpeaking = true
            waveView.setState(WaveView.State.SPEAKING)
            mainHandler.postDelayed({
                isSpeaking = false
                waveView.setState(WaveView.State.IDLE)
                if (continuousMode && continuousActive) {
                    mainHandler.postDelayed({ startListening() }, 500)
                }
            }, (text.length * 60L).coerceAtLeast(1000))
        } catch (e: Exception) {
            logDebug("Speak phone error: ${e.message}")
        }
    }

    private fun speakGemini(text: String) {
        val key = Prefs.getApiKey(this)
        if (key.isEmpty()) {
            speakPhone(text)
            return
        }
        val voice = Prefs.getTtsVoice(this)
        ttsExecutor.execute {
            try {
                val result = GeminiTts.synthesize(key, text, voice, Prefs.getTtsModel(this))
                Prefs.setTtsModel(this, result.model)
                GeminiTts.play(result.audio) { false }
                mainHandler.post {
                    isSpeaking = false
                    waveView.setState(WaveView.State.IDLE)
                    if (continuousMode && continuousActive) {
                        mainHandler.postDelayed({ startListening() }, 500)
                    }
                }
            } catch (e: Exception) {
                logDebug("Gemini TTS error: ${e.message}")
                mainHandler.post { speakPhone(text) }
            }
        }
        isSpeaking = true
        waveView.setState(WaveView.State.SPEAKING)
    }

    private fun hideKeyboard() {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(inputField.windowToken, 0)
    }

    override fun onDestroy() {
        speechRecognizer?.destroy()
        ttsEngine?.stop()
        ttsEngine?.shutdown()
        ttsExecutor.shutdownNow()
        mainHandler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
