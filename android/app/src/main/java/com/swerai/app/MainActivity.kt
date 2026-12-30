package com.swerai.app

import android.Manifest
import android.animation.ObjectAnimator
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Shader
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.AlarmClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.util.Log
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var chatList: RecyclerView
    private lateinit var emptyView: View
    private lateinit var keyWarning: View
    private lateinit var openSettingsButton: TextView
    private lateinit var statusText: TextView
    private lateinit var inputEdit: EditText
    private lateinit var micButton: ImageButton
    private lateinit var sendButton: ImageButton
    private lateinit var imagePickButton: ImageButton
    private lateinit var imagePreview: android.widget.ImageView
    private lateinit var imagePreviewContainer: View
    private lateinit var removeImageButton: ImageButton
    private lateinit var ttsToggle: ImageButton
    private lateinit var newChatButton: ImageButton
    private lateinit var settingsButton: ImageButton

    private val uiMessages = mutableListOf<ChatMessage>()
    private lateinit var adapter: ChatAdapter

    private val executor = Executors.newSingleThreadExecutor()
    private val speechExecutor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var speechToken = 0
    private var keepSpeechOnPause = false
    private var micPulse: ObjectAnimator? = null

    private var activeRequestId = 0
    private lateinit var imagePickerLauncher: androidx.activity.result.ActivityResultLauncher<android.content.Intent>
    private var isLoading = false
    private var isListening = false

    /** Set when the last message came from the microphone: speak, then listen again. */
    private var speakThenListen = false
    private var voiceInput = false

    @Volatile
    private var selectedImageBase64: String = ""
    private var isResumed = false

    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var isTtsReady = false
    private var pendingSpeech: String? = null

    // Typing indicator and live (streaming) reply state.
    private var typingMessage: ChatMessage? = null
    private var statusUpdateRunnable: Runnable? = null
    private var streamingUiIndex = -1
    private var streamingStoreIndex = -1
    private var lastStreamText = ""
    private var pendingStreamText: String? = null
    private var streamUpdateScheduled = false

    private val streamUiRunnable = Runnable {
        streamUpdateScheduled = false
        val text = pendingStreamText ?: return@Runnable
        pendingStreamText = null
        applyStreamText(text)
    }

    private val recognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEvent(eventType: Int, params: Bundle?) {}

        override fun onEndOfSpeech() {
            if (isListening) {
                showStatus(
                    "🎤 Yozib bo'ldim, tahlil qilyapman...",
                    ContextCompat.getColor(this@MainActivity, R.color.muted)
                )
            }
        }

        override fun onError(error: Int) {
            if (!isListening) return
            stopListeningUi()
            val message = when (error) {
                SpeechRecognizer.ERROR_AUDIO ->
                    "Ovoz yozib bo'lmadi. Mikrofonni tekshirib, qayta urinib ko'ring."
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                    "Mikrofon uchun ruxsat kerak. Ruxsat bering yoki matn yozib yuboring."
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                    "Nutqni aniqlash uchun internet kerak. Internetni tekshirib, qayta urinib ko'ring."
                SpeechRecognizer.ERROR_NO_MATCH ->
                    "Gap eshitilmadi. Iltimos, aniqroq va balandroq gapirib, qayta urinib ko'ring."
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
                    "Nutq xizmati band. Birozdan so'ng qayta urinib ko'ring."
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                    "Ovoz eshitilmadi. Mikrofon tugmasini bosib, gapiring."
                SpeechRecognizer.ERROR_SERVER ->
                    "Nutq xizmatida xatolik yuz berdi. Qayta urinib ko'ring."
                12 ->
                    "O'zbek tili uchun nutqni aniqlash mavjud emas. Telefon sozlamalarida boshqa tilni tanlang yoki matn yozib yuboring."
                13 ->
                    "Nutqni aniqlash tili qurilmada mavjud emas. Matn yozib yuboring yoki telefon tilini o'zgartiring."
                SpeechRecognizer.ERROR_CLIENT ->
                    "Nutqni aniqlash to'xtatildi. Qayta urinib ko'ring."
                else ->
                    "Nutqni aniqlab bo'lmadi. Qayta urinib ko'ring yoki matn yozib yuboring."
            }
            Toast.makeText(this@MainActivity, message, Toast.LENGTH_LONG).show()
        }

        override fun onPartialResults(partialResults: Bundle?) {}

        override fun onResults(results: Bundle?) {
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val text = matches?.firstOrNull()?.trim().orEmpty()
            stopListeningUi()
            if (text.isEmpty()) {
                Toast.makeText(
                    this@MainActivity,
                    "Gap eshitilmadi. Qayta urinib ko'ring.",
                    Toast.LENGTH_SHORT
                ).show()
                return
            }
            val normalized = CommandRouter.normalize(text)
            if (normalized in setOf("toxta", "tuxta", "bas", "stop")) {
                speakThenListen = false
                voiceInput = false
                cancelSpeech()
                Toast.makeText(this@MainActivity, "To'xtatildi", Toast.LENGTH_SHORT).show()
                return
            }
            voiceInput = true
            inputEdit.setText(text)
            sendMessage(text)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        bindViews()
        imagePickerLauncher = registerForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
        ) { result ->
            val uri = result.data?.data
            if (result.resultCode == RESULT_OK && uri != null) {
                loadImage(uri)
            }
        }
        setupBrand()
        setupChatList()
        setupInput()
        setupTts()
        setupButtons()
        refreshTtsIcon()
        refreshKeyUi()

        if (Prefs.isWakeWordEnabled(this)) WakeWordService.start(this)

        if (intent?.getBooleanExtra(EXTRA_VOICE_START, false) == true) {
            mainHandler.postDelayed({ if (!isListening) onMicClick() }, 400)
        }

        val handedText = intent?.getStringExtra(EXTRA_VOICE_TEXT)
        if (!handedText.isNullOrBlank()) {
            mainHandler.postDelayed({
                runHandedVoiceText(handedText, voice = true)
            }, 500)
        }

        if (savedInstanceState == null && Prefs.getApiKey(this).isEmpty()) {
            openSettings()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val handedText = intent.getStringExtra(EXTRA_VOICE_TEXT)
        if (!handedText.isNullOrBlank()) {
            mainHandler.postDelayed({
                runHandedVoiceText(handedText, voice = true)
            }, 500)
        }
    }

    private fun runHandedVoiceText(text: String, voice: Boolean) {
        if (isFinishing || isDestroyed) return
        if (isLoading) {
            mainHandler.postDelayed({ runHandedVoiceText(text, voice) }, 400)
            return
        }
        voiceInput = voice
        inputEdit.setText(text)
        sendMessage(text)
    }

    override fun onResume() {
        super.onResume()
        isResumed = true
        WakeWordService.pauseForMain()
        refreshKeyUi()
        val pending = pendingSpeech
        if (pending != null) {
            pendingSpeech = null
            if (Prefs.isTtsEnabled(this)) speak(pending)
        }
    }

    override fun onPause() {
        super.onPause()
        isResumed = false
        if (Prefs.isWakeWordEnabled(this)) {
            if (WakeWordService.isRunning()) WakeWordService.resumeAfterMain() else WakeWordService.start(this)
        }
        if (isListening) {
            try {
                speechRecognizer?.cancel()
            } catch (_: Exception) {
            }
            stopListeningUi()
        }
        if (keepSpeechOnPause) {
            keepSpeechOnPause = false
        } else {
            cancelSpeech()
        }
    }

    override fun onDestroy() {
        activeRequestId++
        statusUpdateRunnable?.let { mainHandler.removeCallbacks(it) }
        statusUpdateRunnable = null
        cancelSpeech()
        stopMicPulse()
        executor.shutdownNow()
        speechExecutor.shutdownNow()
        mainHandler.removeCallbacksAndMessages(null)
        pendingSpeech = null
        try {
            speechRecognizer?.destroy()
        } catch (_: Exception) {
        }
        speechRecognizer = null
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {
        }
        tts = null
        super.onDestroy()
    }

    private fun bindViews() {
        chatList = findViewById(R.id.chatList)
        emptyView = findViewById(R.id.emptyView)
        keyWarning = findViewById(R.id.keyWarning)
        openSettingsButton = findViewById(R.id.openSettingsButton)
        statusText = findViewById(R.id.statusText)
        inputEdit = findViewById(R.id.inputEdit)
        micButton = findViewById(R.id.micButton)
        sendButton = findViewById(R.id.sendButton)
        imagePickButton = findViewById(R.id.imagePickButton)
        imagePreview = findViewById(R.id.imagePreview)
        imagePreviewContainer = findViewById(R.id.imagePreviewContainer)
        removeImageButton = findViewById(R.id.removeImageButton)
        ttsToggle = findViewById(R.id.ttsToggle)
        newChatButton = findViewById(R.id.newChatButton)
        settingsButton = findViewById(R.id.settingsButton)
    }

    private fun setupBrand() {
        val brand = findViewById<TextView>(R.id.brandText)
        brand.addOnLayoutChangeListener { view, left, _, right, _, _, _, _, _ ->
            val width = (right - left).toFloat()
            if (width > 0f) {
                (view as TextView).paint.shader = LinearGradient(
                    0f,
                    0f,
                    width,
                    0f,
                    intArrayOf(0xFFFFFFFF.toInt(), 0xFFA5B4FC.toInt(), 0xFF22D3EE.toInt()),
                    floatArrayOf(0f, 0.55f, 1f),
                    Shader.TileMode.CLAMP
                )
                view.invalidate()
            }
        }
    }

    private fun setupChatList() {
        uiMessages.addAll(ChatStore.messages)
        adapter = ChatAdapter(uiMessages)
        val layoutManager = LinearLayoutManager(this)
        layoutManager.stackFromEnd = true
        chatList.layoutManager = layoutManager
        chatList.adapter = adapter
        updateEmptyState()
        if (uiMessages.isNotEmpty()) {
            chatList.post { chatList.scrollToPosition(uiMessages.size - 1) }
        }
    }

    private fun setupInput() {
        imagePickButton.setOnClickListener { pickImage() }
        removeImageButton.setOnClickListener { clearImage() }
        sendButton.setOnClickListener { sendMessage(inputEdit.text.toString()) }
        micButton.setOnClickListener { onMicClick() }
        inputEdit.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND ||
                actionId == EditorInfo.IME_ACTION_DONE ||
                actionId == EditorInfo.IME_ACTION_GO
            ) {
                sendMessage(inputEdit.text.toString())
                true
            } else {
                false
            }
        }
    }

    private fun pickImage() {
        val intent = Intent(Intent.ACTION_GET_CONTENT)
        intent.type = "image/*"
        imagePickerLauncher.launch(Intent.createChooser(intent, "Rasm tanlang"))
    }

    private fun clearImage() {
        selectedImageBase64 = ""
        imagePreviewContainer.visibility = View.GONE
    }

    private fun loadImage(uri: android.net.Uri) {
        executor.execute {
            try {
                val bitmap = android.provider.MediaStore.Images.Media.getBitmap(contentResolver, uri)
                val scaled = scaleBitmap(bitmap, 1024)
                val out = java.io.ByteArrayOutputStream()
                scaled.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, out)
                val bytes = out.toByteArray()
                val b64 = android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
                mainHandler.post {
                    selectedImageBase64 = b64
                    imagePreview.setImageBitmap(scaled)
                    imagePreviewContainer.visibility = View.VISIBLE
                }
            } catch (e: Exception) {
                mainHandler.post {
                    Toast.makeText(this@MainActivity, "Rasmni o'qib bo'lmadi", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun scaleBitmap(src: android.graphics.Bitmap, maxSize: Int): android.graphics.Bitmap {
        val w = src.width
        val h = src.height
        if (w <= maxSize && h <= maxSize) return src
        val ratio = maxSize.toFloat() / kotlin.math.max(w, h)
        val nw = (w * ratio).toInt().coerceAtLeast(1)
        val nh = (h * ratio).toInt().coerceAtLeast(1)
        return android.graphics.Bitmap.createScaledBitmap(src, nw, nh, true)
    }

    private fun setupButtons() {
        ttsToggle.setOnClickListener { toggleTts() }
        newChatButton.setOnClickListener { startNewChat() }
        settingsButton.setOnClickListener { openSettings() }
        openSettingsButton.setOnClickListener { openSettings() }
        keyWarning.setOnClickListener { openSettings() }
    }

    private fun setupTts() {
        tts = TextToSpeech(this) { status ->
            val engine = tts
            if (status == TextToSpeech.SUCCESS && engine != null) {
                val uzUz = Locale.forLanguageTag("uz-UZ")
                val uz = Locale.forLanguageTag("uz")
                var selected = false
                try {
                    val voices = engine.voices.orEmpty()
                    val bestUz = voices
                        .filter { it.locale.language.equals("uz", ignoreCase = true) }
                        .sortedByDescending { voice ->
                            var score = 0
                            if (voice.locale == uzUz) score += 2 else score += 1
                            if (!voice.isNetworkConnectionRequired) score += 1
                            score
                        }
                        .firstOrNull()
                    if (bestUz != null) {
                        try {
                            if (engine.setVoice(bestUz) == TextToSpeech.SUCCESS) {
                                engine.language = bestUz.locale
                                selected = true
                            }
                        } catch (_: Exception) {
                            selected = false
                        }
                    }
                } catch (_: Exception) {
                }
                if (!selected) {
                    when {
                        engine.isLanguageAvailable(uzUz) >= TextToSpeech.LANG_AVAILABLE ->
                            engine.language = uzUz
                        engine.isLanguageAvailable(uz) >= TextToSpeech.LANG_AVAILABLE ->
                            engine.language = uz
                        else ->
                            engine.language = Locale.getDefault()
                    }
                }
                engine.setSpeechRate(0.95f)
                engine.setPitch(1.0f)
                try {
                    engine.setOnUtteranceProgressListener(
                        object : android.speech.tts.UtteranceProgressListener() {
                            override fun onStart(utteranceId: String?) {}
                            override fun onDone(utteranceId: String?) {
                                mainHandler.post { maybeAutoListen() }
                            }
                            override fun onError(utteranceId: String?) {}
                        }
                    )
                } catch (_: Exception) {
                }
                isTtsReady = true
                val pending = pendingSpeech
                pendingSpeech = null
                if (pending != null && Prefs.isTtsEnabled(this@MainActivity) && isResumed) {
                    speak(pending)
                } else if (pending != null) {
                    pendingSpeech = pending
                }
            } else {
                isTtsReady = false
            }
        }
    }

    private fun speak(text: String) {
        if (!Prefs.isTtsEnabled(this)) return
        val clean = cleanForSpeech(text)
        if (clean.isBlank()) return
        cancelSpeech()
        if (!isResumed) {
            pendingSpeech = clean
            return
        }
        if (Prefs.getVoiceMode(this) == Prefs.VOICE_PHONE) {
            speakWithPhone(clean, null)
            return
        }
        val apiKey = Prefs.getApiKey(this)
        if (apiKey.isEmpty()) {
            speakWithPhone(clean, null)
            return
        }
        val token = speechToken
        val voice = Prefs.getTtsVoice(this)
        val savedModel = Prefs.getTtsModel(this)
        speechExecutor.execute {
            try {
                val result = GeminiTts.synthesize(apiKey, clean, voice, savedModel)
                Prefs.setTtsModel(this, result.model)
                if (token != speechToken) return@execute
                GeminiTts.play(result.audio) { token != speechToken }
                if (token == speechToken) mainHandler.post { maybeAutoListen() }
            } catch (e: Exception) {
                if (token != speechToken) return@execute
                mainHandler.post {
                    if (token != speechToken) return@post
                    if (isFinishing || isDestroyed) return@post
                    speakWithPhone(clean, shortReason(e.message))
                }
            }
        }
    }

    private fun shortReason(message: String?): String {
        val clean = (message ?: "Gemini ovozi ishlamadi").replace(Regex("\\s+"), " ").trim()
        return if (clean.length > 160) clean.take(157) + "..." else clean
    }

    private fun speakWithPhone(text: String, geminiError: String?) {
        val engine = tts
        if (engine == null || !isTtsReady) {
            pendingSpeech = text
            if (geminiError != null) showSpeechError(geminiError)
            return
        }
        var ok = false
        try {
            val result = engine.speak(
                text,
                TextToSpeech.QUEUE_FLUSH,
                null,
                "swer-ai-" + System.nanoTime()
            )
            if (result != TextToSpeech.ERROR) {
                ok = true
            } else {
                engine.language = Locale.getDefault()
                val second = engine.speak(
                    text,
                    TextToSpeech.QUEUE_FLUSH,
                    null,
                    "swer-ai-fallback-" + System.nanoTime()
                )
                ok = second != TextToSpeech.ERROR
            }
        } catch (_: Exception) {
            ok = false
        }
        if (!ok) {
            showSpeechError(geminiError)
        } else if (geminiError != null) {
            val notice = if (geminiError == GeminiTts.TTS_QUOTA_MESSAGE) {
                geminiError
            } else {
                "Gemini ovozi ishlamadi, telefon ovozi ishlatildi. Sabab: $geminiError"
            }
            Toast.makeText(this, notice, Toast.LENGTH_LONG).show()
        }
    }

    private fun showSpeechError(reason: String?) {
        val message = if (reason.isNullOrBlank()) {
            "Ovoz chiqarib bo'lmadi. Sozlamalarni tekshiring."
        } else {
            "Ovoz chiqarib bo'lmadi: $reason"
        }
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private fun cancelSpeech() {
        speechToken++
        pendingSpeech = null
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
    }

    private fun cleanForSpeech(text: String): String {
        var cleaned = text
        cleaned = cleaned.replace(Regex("```[\\s\\S]*?```"), " kod yozdim ")
        cleaned = cleaned.replace(Regex("https?://\\S+"), " ")
        cleaned = cleaned.replace(Regex("\\[([^\\]]+)]\\([^)]+\\)")) { match ->
            match.groupValues[1]
        }
        cleaned = cleaned.replace(Regex("\\([^)]*\\)"), " ")
        cleaned = cleaned.replace(Regex("[*_#`>~|]"), " ")
        cleaned = cleaned.replace(Regex("[^\\p{L}\\p{N}\\p{P}\\s]"), " ")
        cleaned = cleaned.replace(Regex("\\s+"), " ").trim()
        val max = TextToSpeech.getMaxSpeechInputLength().coerceAtLeast(500)
        return if (cleaned.length > max) cleaned.take(max) else cleaned
    }

    private fun toggleTts() {
        val enabled = !Prefs.isTtsEnabled(this)
        Prefs.setTtsEnabled(this, enabled)
        if (!enabled) cancelSpeech()
        refreshTtsIcon()
        Toast.makeText(
            this,
            if (enabled) "Ovozli o'qish yoqildi" else "Ovozli o'qish o'chirildi",
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun refreshTtsIcon() {
        val enabled = Prefs.isTtsEnabled(this)
        ttsToggle.setImageResource(if (enabled) R.drawable.ic_volume_up else R.drawable.ic_volume_off)
        ttsToggle.imageTintList = ColorStateList.valueOf(
            ContextCompat.getColor(this, if (enabled) R.color.accent_2 else R.color.muted)
        )
        ttsToggle.contentDescription =
            if (enabled) "Ovozli o'qishni o'chirish" else "Ovozli o'qishni yoqish"
    }

    private fun refreshKeyUi() {
        val provider = Prefs.getProvider(this)
        val hasKey = Prefs.getApiKeyFor(this, provider).isNotEmpty()
        keyWarning.visibility = if (hasKey) View.GONE else View.VISIBLE
    }

    private fun isNetworkAvailable(): Boolean {
        val cm = getSystemService(CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun openSettings() {
        startActivity(Intent(this, SettingsActivity::class.java))
    }

    private fun startNewChat() {
        if (isListening) stopListening()
        activeRequestId++
        statusUpdateRunnable?.let { mainHandler.removeCallbacks(it) }
        statusUpdateRunnable = null
        if (isLoading) setLoading(false)
        removeTyping()
        resetStreamState()
        ChatStore.clear()
        uiMessages.clear()
        adapter.notifyDataSetChanged()
        updateEmptyState()
        hideStatus()
        cancelSpeech()
        Toast.makeText(this, "Yangi suhbat boshlandi", Toast.LENGTH_SHORT).show()
    }

    private fun updateEmptyState() {
        emptyView.visibility = if (uiMessages.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun scrollToBottom() {
        chatList.post {
            if (uiMessages.isNotEmpty()) {
                chatList.scrollToPosition(uiMessages.size - 1)
            }
        }
    }

    private fun appendMessage(message: ChatMessage) {
        ChatStore.add(message)
        uiMessages.add(message)
        adapter.notifyItemInserted(uiMessages.size - 1)
        updateEmptyState()
        scrollToBottom()
    }

    private fun showTyping() {
        removeTyping()
        val message = ChatMessage(ChatStore.ROLE_MODEL, "", isTyping = true)
        typingMessage = message
        uiMessages.add(message)
        adapter.notifyItemInserted(uiMessages.size - 1)
        updateEmptyState()
        scrollToBottom()
    }

    private fun removeTyping() {
        val message = typingMessage ?: return
        val index = uiMessages.indexOf(message)
        typingMessage = null
        if (index >= 0) {
            uiMessages.removeAt(index)
            adapter.notifyItemRemoved(index)
        }
    }

    private fun resetStreamState() {
        mainHandler.removeCallbacks(streamUiRunnable)
        streamUpdateScheduled = false
        pendingStreamText = null
        lastStreamText = ""
        streamingUiIndex = -1
        streamingStoreIndex = -1
    }

    private fun scheduleStreamText(full: String) {
        val text = full.trim()
        if (text.isEmpty() || text == lastStreamText) return
        pendingStreamText = text
        if (!streamUpdateScheduled) {
            streamUpdateScheduled = true
            mainHandler.postDelayed(streamUiRunnable, 70)
        }
    }

    private fun applyStreamText(text: String) {
        if (streamingUiIndex < 0) {
            removeTyping()
            val message = ChatMessage(ChatStore.ROLE_MODEL, text)
            ChatStore.add(message)
            uiMessages.add(message)
            streamingStoreIndex = ChatStore.messages.size - 1
            streamingUiIndex = uiMessages.size - 1
            adapter.notifyItemInserted(streamingUiIndex)
            updateEmptyState()
        } else if (streamingUiIndex in uiMessages.indices) {
            val old = uiMessages[streamingUiIndex]
            if (old.text == text) return
            val updated = old.copy(text = text)
            uiMessages[streamingUiIndex] = updated
            if (streamingStoreIndex in ChatStore.messages.indices) {
                ChatStore.messages[streamingStoreIndex] = updated
            }
            adapter.notifyItemChanged(streamingUiIndex)
        }
        lastStreamText = text
        scrollToBottom()
    }

    private fun sendMessage(raw: String) {
        val text = raw.trim()
        if (isLoading) return
        if (text.isEmpty() && selectedImageBase64.isEmpty()) return

        val provider = Prefs.getProvider(this)
        val apiKey = Prefs.getApiKeyFor(this, provider)
        val imageToSend = selectedImageBase64
        inputEdit.setText("")
        hideKeyboard()
        cancelSpeech()
        resetStreamState()

        val missingMsg = when (provider) {
            Prefs.PROVIDER_OPENAI -> "OpenAI API kaliti kiritilmagan. Sozlamalarga o'tib, kalitni kiriting."
            Prefs.PROVIDER_DEEPSEEK -> "DeepSeek API kaliti kiritilmagan. Sozlamalarga o'tib, kalitni kiriting."
            Prefs.PROVIDER_CLAUDE -> "Claude API kaliti kiritilmagan. Sozlamalarga o'tib, kalitni kiriting."
            Prefs.PROVIDER_OPENROUTER -> "OpenRouter API kaliti kiritilmagan. Sozlamalarga o'tib, kalitni kiriting."
            Prefs.PROVIDER_GROQ -> "Groq API kaliti kiritilmagan. Sozlamalarga o'tib, kalitni kiriting."
            else -> GeminiClient.MISSING_KEY_MESSAGE
        }
        if (apiKey.isEmpty()) {
            appendMessage(ChatMessage(ChatStore.ROLE_USER, text.ifEmpty { "📷 Rasm" }))
            appendMessage(
                ChatMessage(
                    ChatStore.ROLE_MODEL,
                    "⚠️ $missingMsg",
                    isError = true
                )
            )
            refreshKeyUi()
            return
        }

        if (!isNetworkAvailable()) {
            appendMessage(ChatMessage(ChatStore.ROLE_USER, text))
            appendMessage(
                ChatMessage(
                    ChatStore.ROLE_MODEL,
                    "⚠️ " + GeminiClient.NETWORK_ERROR_MESSAGE,
                    isError = true
                )
            )
            return
        }

        if (isListening) stopListening()
        speakThenListen = voiceInput
        voiceInput = false

        appendMessage(ChatMessage(ChatStore.ROLE_USER, text.ifEmpty { "📷 Rasm" }))
        if (imageToSend.isNotEmpty()) clearImage()
        setLoading(true)
        showTyping()
        val requestId = ++activeRequestId
        val startedAt = System.currentTimeMillis()

        val lowerText = text.lowercase(Locale.ROOT)
        if (lowerText.startsWith("rasm yasa") || lowerText.startsWith("rasm yarat") ||
            lowerText.contains("rasmini yasa") || lowerText.startsWith("rasm chiz")
        ) {
            runImageGeneration(requestId, text)
            return
        }
        if (lowerText.startsWith("video qil") || lowerText.startsWith("video yasa") ||
            lowerText.startsWith("video yarat")
        ) {
            runVideoGeneration(requestId, text)
            return
        }

        val command = CommandRouter.parse(text)
        if (command != null) {
            runCommand(requestId, command)
            return
        }

        var userName = Prefs.getUserName(this)
        val detected = NameDetector.detect(text, ChatStore.awaitingName)
        if (detected != null) {
            userName = detected
            Prefs.setUserName(this, detected)
            ChatStore.awaitingName = false
        }

        val history = ChatStore.messages.toList()
        val askNameNext = userName.isEmpty()
        val systemPrompt = GeminiClient.buildSystemPrompt(userName.ifEmpty { null })

        executor.execute {
            try {
                val modelPref = Prefs.getModelFor(this@MainActivity, provider)
                val reply = if (provider == Prefs.PROVIDER_GEMINI) {
                    GeminiClient.generate(
                        apiKey,
                        systemPrompt,
                        history,
                        modelPref,
                        imageToSend
                    ) { full ->
                        mainHandler.post {
                            if (isFinishing || isDestroyed) return@post
                            if (requestId != activeRequestId) return@post
                            scheduleStreamText(full)
                        }
                    }
                } else {
                    AiService.generate(
                        provider,
                        apiKey,
                        modelPref,
                        systemPrompt,
                        history,
                        imageToSend
                    ) { full ->
                        mainHandler.post {
                            if (isFinishing || isDestroyed) return@post
                            if (requestId != activeRequestId) return@post
                            scheduleStreamText(full)
                        }
                    }
                }
                val elapsed = System.currentTimeMillis() - startedAt
                Log.i(LOG_TAG, "chat reply ready in ${elapsed}ms (model=${GeminiClient.lastModel})")
                mainHandler.post {
                    if (isFinishing || isDestroyed) return@post
                    if (requestId != activeRequestId) return@post
                    onReply(requestId, reply, askNameNext)
                }
            } catch (e: GeminiException) {
                mainHandler.post {
                    if (isFinishing || isDestroyed) return@post
                    if (requestId != activeRequestId) return@post
                    onFailure(requestId, e.message ?: "Xatolik yuz berdi. Qayta urinib ko'ring.")
                }
            } catch (e: Exception) {
                mainHandler.post {
                    if (isFinishing || isDestroyed) return@post
                    if (requestId != activeRequestId) return@post
                    onFailure(requestId, "Kutilmagan xatolik yuz berdi. Qayta urinib ko'ring.")
                }
            }
        }
    }

    private fun runCommand(requestId: Int, command: CommandAction) {
        when (command) {
            is CommandAction.Weather -> {
                executor.execute {
                    val reply = try {
                        WeatherClient.fetch(command.city)
                    } catch (e: GeminiException) {
                        e.message ?: WeatherClient.SERVICE_ERROR
                    } catch (e: Exception) {
                        WeatherClient.SERVICE_ERROR
                    }
                    mainHandler.post {
                        if (isFinishing || isDestroyed) return@post
                        if (requestId != activeRequestId) return@post
                        onReply(requestId, "🌤️ $reply", false)
                    }
                }
            }
            is CommandAction.Call -> handleCall(requestId, command.contact)
            is CommandAction.Sms -> handleMessage(requestId, command.contact, command.message, false)
            is CommandAction.WhatsApp -> handleMessage(requestId, command.contact, command.message, true)
            is CommandAction.Alarm -> handleAlarm(requestId, command.text)
            CommandAction.Music -> handleMusic(requestId)
            CommandAction.Time -> {
                val cal = java.util.Calendar.getInstance()
                val hh = String.format(Locale.ROOT, "%02d", cal.get(java.util.Calendar.HOUR_OF_DAY))
                val mm = String.format(Locale.ROOT, "%02d", cal.get(java.util.Calendar.MINUTE))
                onReply(requestId, "Hozir soat $hh:$mm", false)
            }
            CommandAction.Battery -> handleBattery(requestId)
            CommandAction.VolumeUp -> handleVolume(requestId, true)
            CommandAction.VolumeDown -> handleVolume(requestId, false)
            CommandAction.FlashlightOn -> handleFlashlight(requestId, true)
            CommandAction.FlashlightOff -> handleFlashlight(requestId, false)
            CommandAction.BrightnessUp -> handleBrightness(requestId, true)
            CommandAction.BrightnessDown -> handleBrightness(requestId, false)
            CommandAction.WifiSettings -> handleWifiSettings(requestId)
            CommandAction.BluetoothSettings -> handleBluetoothSettings(requestId)
            is CommandAction.Timer -> handleTimer(requestId, command.text)
            CommandAction.ReadScreen -> handleReadScreen(requestId)
            CommandAction.StopListening -> {
                speakThenListen = false
                setLoading(false)
                removeTyping()
                appendMessage(ChatMessage(ChatStore.ROLE_MODEL, "Mayli, to'xtadim."))
            }
            is CommandAction.OpenApp -> {
                executor.execute {
                    var found = AppFinder.find(this@MainActivity, command.query)
                    if (found == null) {
                        val key = Prefs.getApiKey(this@MainActivity)
                        if (key.isNotEmpty() && isNetworkAvailable()) {
                            found = try {
                                val apps = AppFinder.installedApps(this@MainActivity)
                                val labels = apps.map { it.label }.distinct().take(150)
                                if (labels.isEmpty()) {
                                    null
                                } else {
                                    val pick = GeminiClient.generate(
                                        key,
                                        GeminiClient.buildAppPickPrompt(command.query, labels),
                                        listOf(ChatMessage(ChatStore.ROLE_USER, command.query))
                                    )
                                    GeminiClient.pickAppFromReply(pick, apps)
                                }
                            } catch (_: Exception) {
                                null
                            }
                        }
                    }
                    val app = found
                    mainHandler.post {
                        if (isFinishing || isDestroyed) return@post
                        if (requestId != activeRequestId) return@post
                        if (app == null) {
                            onReply(
                                requestId,
                                "Bunday ilova topilmadi. Ilova nomini aniq ayting, masalan: " +
                                    "«Kamerani och» yoki «Galereyani och».",
                                false
                            )
                            return@post
                        }
                        keepSpeechOnPause = true
                        val opened = AppFinder.open(this@MainActivity, app.packageName)
                        if (opened) {
                            onReply(requestId, "Ochdim: ${app.label}", false)
                        } else {
                            keepSpeechOnPause = false
                            onReply(requestId, "${app.label} ilovasini ochib bo'lmadi.", false)
                        }
                    }
                }
            }
        }
    }

    private fun handleCall(requestId: Int, contactName: String) {
        val matches = ContactHelper.find(this, contactName)
        if (matches.isEmpty()) {
            onReply(requestId, "«$contactName» degan kontakt topilmadi. Ismni aniq ayting.", false)
            return
        }
        if (matches.size > 1) {
            val names = matches.take(3).joinToString(", ") { it.name }
            onReply(requestId, "Bir nechta kontakt topildi: $names. Qaysi biriga qo'ng'iroq qilay?", false)
            return
        }
        val match = matches.first()
        if (!ContactHelper.canCall(this)) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.CALL_PHONE),
                REQUEST_CALL_PHONE
            )
            onReply(requestId, "Qo'ng'iroq uchun ruxsat bering, so'ng qayta urinib ko'ring.", false)
            return
        }
        android.app.AlertDialog.Builder(this)
            .setTitle("Qo'ng'iroq")
            .setMessage("${match.name} (${match.number}) ga qo'ng'iroq qilaymi?")
            .setPositiveButton("Ha") { _, _ ->
                keepSpeechOnPause = true
                val ok = ContactHelper.dial(this, match.number)
                if (!ok) {
                    keepSpeechOnPause = false
                    onReply(requestId, "Qo'ng'iroqni boshlab bo'lmadi.", false)
                } else {
                    speakThenListen = false
                    onReply(requestId, "${match.name}ga qo'ng'iroq qilyapman", false)
                }
            }
            .setNegativeButton("Yo'q") { _, _ ->
                onReply(requestId, "Bekor qilindi.", false)
            }
            .setCancelable(false)
            .show()
    }

    private fun handleMessage(requestId: Int, contactName: String, message: String, whatsapp: Boolean) {
        val matches = ContactHelper.find(this, contactName)
        if (matches.isEmpty()) {
            onReply(requestId, "«$contactName» degan kontakt topilmadi. Ismni aniq ayting.", false)
            return
        }
        if (matches.size > 1) {
            val names = matches.take(3).joinToString(", ") { it.name }
            onReply(requestId, "Bir nechta kontakt topildi: $names. Qaysi biriga yozay?", false)
            return
        }
        if (message.isBlank()) {
            onReply(requestId, "Xabar matnini ayting. Masalan: «${matches.first().name}ga SMS: salom». ", false)
            return
        }
        val match = matches.first()
        if (whatsapp) {
            val ok = ContactHelper.openWhatsApp(this, match.number, message)
            if (!ok) {
                onReply(requestId, "Xabarni yuborib bo'lmadi.", false)
                return
            }
            onReply(requestId, "${match.name}ga WhatsApp yubordim: $message", false)
            return
        }
        if (!ContactHelper.canSms(this)) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.SEND_SMS),
                REQUEST_SEND_SMS
            )
            onReply(requestId, "SMS uchun ruxsat bering, so'ng qayta urinib ko'ring.", false)
            return
        }
        speak("${match.name}ga SMS: $message. Yuboraymi?")
        android.app.AlertDialog.Builder(this)
            .setTitle("SMS")
            .setMessage("${match.name} (${match.number}) ga:\n\"$message\"\n\nYuborilsinmi?")
            .setPositiveButton("Yuborish") { _, _ ->
                val ok = ContactHelper.sendSms(this, match.number, message)
                if (!ok) {
                    onReply(requestId, "Xabarni yuborib bo'lmadi.", false)
                } else {
                    onReply(requestId, "${match.name}ga SMS yubordim: $message", false)
                }
            }
            .setNegativeButton("Bekor") { _, _ ->
                onReply(requestId, "Bekor qilindi.", false)
            }
            .setCancelable(false)
            .show()
    }

    private fun handleAlarm(requestId: Int, text: String) {
        val clean = text.trim()
        var hour = -1
        var minute = 0
        Regex("(\\d{1,2})[:.](\\d{2})").find(clean)?.let { m ->
            hour = m.groupValues[1].toIntOrNull() ?: -1
            minute = m.groupValues[2].toIntOrNull() ?: 0
        }
        if (hour < 0) {
            Regex("soat\\s+(\\d{1,2})").find(clean.lowercase(Locale.ROOT))?.let { m ->
                hour = m.groupValues[1].toIntOrNull() ?: -1
            }
        }
        if (hour < 0) {
            Regex("(\\d{1,2})\\s*(daqiqa|minut)").find(clean.lowercase(Locale.ROOT))?.let { m ->
                minute = m.groupValues[1].toIntOrNull() ?: 0
            }
            if (minute <= 0) {
                onReply(requestId, "Soat nechida eslatay? Masalan: «soat 7 da eslat». ", false)
                return
            }
            val cal = java.util.Calendar.getInstance()
            cal.add(java.util.Calendar.MINUTE, minute)
            hour = cal.get(java.util.Calendar.HOUR_OF_DAY)
            minute = cal.get(java.util.Calendar.MINUTE)
        }
        if (hour !in 0..23) {
            onReply(requestId, "Vaqtni tushunmadim. Masalan: «ertaga soat 7 da eslat». ", false)
            return
        }
        val label = clean
            .replace(Regex("soat\\s+\\d{1,2}"), "")
            .replace(Regex("\\d{1,2}\\s*(daqiqa|minut)"), "")
            .replace("da ", " ")
            .trim()
            .ifEmpty { "SWER-AI eslatmasi" }
        try {
            val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                putExtra(AlarmClock.EXTRA_HOUR, hour)
                putExtra(AlarmClock.EXTRA_MINUTES, minute)
                putExtra(AlarmClock.EXTRA_MESSAGE, label)
                putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        } catch (_: Exception) {
            onReply(requestId, "Budilnikni qo'yib bo'lmadi.", false)
            return
        }
        val hh = String.format(Locale.ROOT, "%02d", hour)
        val mm = String.format(Locale.ROOT, "%02d", minute)
        onReply(requestId, "Eslatma qo'ydim: soat $hh:$mm — $label", false)
    }

    private fun handleMusic(requestId: Int) {
        executor.execute {
            val app = AppFinder.find(this@MainActivity, "musiqa")
            var opened = false
            if (app != null) {
                keepSpeechOnPause = true
                opened = AppFinder.open(this@MainActivity, app.packageName)
            }
            val label = app?.label
            mainHandler.post {
                if (isFinishing || isDestroyed) return@post
                if (requestId != activeRequestId) return@post
                if (opened && label != null) {
                    speakThenListen = false
                    onReply(requestId, "$label ochildi", false)
                } else {
                    keepSpeechOnPause = false
                    onReply(requestId, "Musiqa ilovasi topilmadi.", false)
                }
            }
        }
    }

    private fun handleReadScreen(requestId: Int) {
        val screen = SwerAccessibilityService.lastScreenText.trim()
        if (screen.isEmpty()) {
            onReply(
                requestId,
                "Ekrandagi matnni o'qish uchun sozlamalarda ekran matnini o'qish ruxsatini yoqing.",
                false
            )
            return
        }
        val short = if (screen.length > 900) screen.take(900) + "..." else screen
        onReply(requestId, "Ekranda shunday yozilgan: $short", false)
    }

    private fun handleBattery(requestId: Int) {
        val bm = getSystemService(android.content.Context.BATTERY_SERVICE) as? android.os.BatteryManager
        val level = bm?.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        val charging = bm?.isCharging == true
        val text = if (level >= 0) {
            "Batareya: $level%" + if (charging) " (zaryad olmoqda)" else ""
        } else {
            "Batareya holatini aniqlab bo'lmadi."
        }
        onReply(requestId, text, false)
    }

    private fun handleVolume(requestId: Int, up: Boolean) {
        val am = getSystemService(android.content.Context.AUDIO_SERVICE) as? android.media.AudioManager ?: run {
            onReply(requestId, "Ovozni boshqarib bo'lmadi.", false); return
        }
        val stream = android.media.AudioManager.STREAM_MUSIC
        val step = if (up) android.media.AudioManager.ADJUST_RAISE else android.media.AudioManager.ADJUST_LOWER
        am.adjustStreamVolume(stream, step, android.media.AudioManager.FLAG_SHOW_UI)
        val cur = am.getStreamVolume(stream)
        val max = am.getStreamMaxVolume(stream)
        onReply(requestId, if (up) "Ovoz oshirildi ($cur/$max)" else "Ovoz pasaytirildi ($cur/$max)", false)
    }

    private fun handleFlashlight(requestId: Int, on: Boolean) {
        try {
            val cm = getSystemService(android.content.Context.CAMERA_SERVICE) as? android.hardware.camera2.CameraManager
            val cameraId = cm?.cameraIdList?.firstOrNull()
            if (cm == null || cameraId == null) {
                onReply(requestId, "Chiroq topilmadi.", false); return
            }
            cm.setTorchMode(cameraId, on)
            onReply(requestId, if (on) "Chiroq yoqildi" else "Chiroq o'chirildi", false)
        } catch (e: Exception) {
            onReply(requestId, "Chiroqni boshqarib bo'lmadi: ${e.message}", false)
        }
    }

    private fun handleBrightness(requestId: Int, up: Boolean) {
        if (android.provider.Settings.System.canWrite(this)) {
            try {
                val cr = contentResolver
                val cur = android.provider.Settings.System.getInt(cr, android.provider.Settings.System.SCREEN_BRIGHTNESS, 128)
                val step = if (up) 40 else -40
                val next = (cur + step).coerceIn(1, 255)
                android.provider.Settings.System.putInt(cr, android.provider.Settings.System.SCREEN_BRIGHTNESS, next)
                android.provider.Settings.System.putInt(cr, android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE, android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
                onReply(requestId, if (up) "Yorug'lik oshirildi" else "Yorug'lik pasaytirildi", false)
            } catch (e: Exception) {
                onReply(requestId, "Yorug'likni o'zgartirib bo'lmadi.", false)
            }
        } else {
            val intent = Intent(android.provider.Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                data = android.net.Uri.parse("package:$packageName")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
            onReply(requestId, "Yorug'likni o'zgartirish uchun ruxsat bering.", false)
        }
    }

    private fun handleWifiSettings(requestId: Int) {
        try {
            startActivity(Intent(android.provider.Settings.ACTION_WIFI_SETTINGS).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
            onReply(requestId, "Wi-Fi sozlamalari ochildi", false)
        } catch (e: Exception) {
            onReply(requestId, "Wi-Fi sozlamalarini ochib bo'lmadi.", false)
        }
    }

    private fun handleBluetoothSettings(requestId: Int) {
        try {
            startActivity(Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
            onReply(requestId, "Bluetooth sozlamalari ochildi", false)
        } catch (e: Exception) {
            onReply(requestId, "Bluetooth sozlamalarini ochib bo'lmadi.", false)
        }
    }

    private fun handleTimer(requestId: Int, text: String) {
        var minutes = 0
        Regex("(\\d{1,3})\\s*(daqiqa|minut|minute)").find(text.lowercase(Locale.ROOT))?.let { m ->
            minutes = m.groupValues[1].toIntOrNull() ?: 0
        }
        if (minutes <= 0) {
            Regex("(\\d{1,3})").find(text)?.let { m ->
                minutes = m.groupValues[1].toIntOrNull() ?: 0
            }
        }
        if (minutes <= 0) {
            onReply(requestId, "Necha daqiqalik taymer? Masalan: «5 daqiqalik taymer». ", false)
            return
        }
        try {
            val intent = Intent(android.provider.AlarmClock.ACTION_SET_TIMER).apply {
                putExtra(android.provider.AlarmClock.EXTRA_LENGTH, minutes * 60)
                putExtra(android.provider.AlarmClock.EXTRA_MESSAGE, text)
                putExtra(android.provider.AlarmClock.EXTRA_SKIP_UI, true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
            onReply(requestId, "$minutes daqiqalik taymer qo'ydim", false)
        } catch (e: Exception) {
            onReply(requestId, "Taymerni qo'yib bo'lmadi.", false)
        }
    }

    private fun runImageGeneration(requestId: Int, text: String) {
        val prompt = text.replace(Regex("(?i)rasm (yasa|yarat|chiz).*?:?"), "").trim()
            .ifEmpty { text }
        val apiKey = Prefs.getApiKeyFor(this, Prefs.PROVIDER_GEMINI)
        if (apiKey.isEmpty()) {
            onReply(requestId, "Rasm yaratish uchun Gemini API kaliti kerak. Sozlamalarga o'ting.", false)
            return
        }
        executor.execute {
            try {
                val (b64, mime) = ImageGenerator.generate(apiKey, prompt)
                val saved = ImageGenerator.saveToGallery(this@MainActivity, b64, mime)
                mainHandler.post {
                    if (isFinishing || isDestroyed) return@post
                    if (requestId != activeRequestId) return@post
                    val msg = if (saved != null) {
                        "Rasm yaratildi va galereyaga saqlandi.\nIstak: $prompt"
                    } else {
                        "Rasm yaratildi, lekin galereyaga saqlab bo'lmadi.\nIstak: $prompt"
                    }
                    onReply(requestId, msg, false)
                }
            } catch (e: Exception) {
                mainHandler.post {
                    if (isFinishing || isDestroyed) return@post
                    if (requestId != activeRequestId) return@post
                    onReply(requestId, "Rasm yaratib bo'lmadi: ${e.message}", false)
                }
            }
        }
    }

    private fun runVideoGeneration(requestId: Int, text: String) {
        val prompt = text.replace(Regex("(?i)video (qil|yasa|yarat).*?:?"), "").trim()
            .ifEmpty { text }
        val apiKey = Prefs.getApiKeyFor(this, Prefs.PROVIDER_GEMINI)
        if (apiKey.isEmpty()) {
            onReply(requestId, "Video yaratish uchun Gemini API kaliti kerak. Sozlamalarga o'ting.", false)
            return
        }
        executor.execute {
            val bytes = try {
                ImageGenerator.generateVideo(apiKey, prompt)
            } catch (_: Exception) {
                null
            }
            mainHandler.post {
                if (isFinishing || isDestroyed) return@post
                if (requestId != activeRequestId) return@post
                if (bytes != null) {
                    try {
                        val name = "SWER-AI-${System.currentTimeMillis()}.mp4"
                        val values = android.content.ContentValues().apply {
                            put(android.provider.MediaStore.Video.Media.DISPLAY_NAME, name)
                            put(android.provider.MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                                put(android.provider.MediaStore.Video.Media.RELATIVE_PATH, "Movies/SWER-AI")
                            }
                        }
                        val uri = contentResolver.insert(android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                        uri?.let { contentResolver.openOutputStream(it)?.use { os -> os.write(bytes) } }
                    } catch (_: Exception) {
                    }
                    onReply(requestId, "Video yaratildi va galereyaga saqlandi.\nIstak: $prompt", false)
                } else {
                    onReply(
                        requestId,
                        "Video yaratib bo'lmadi. Gemini Veo modeli sizning kalitda ishlamadi yoki pullik. " +
                            "Hozircha rasm yaratish ishlaydi: «rasm yasa: ...».",
                        false
                    )
                }
            }
        }
    }

    private fun maybeAutoListen() {
        if (!speakThenListen) return
        if (!isResumed || isFinishing || isDestroyed) return
        if (isLoading) return
        if (!Prefs.isContinuousVoice(this)) return
        mainHandler.postDelayed({
            if (isResumed && !isFinishing && !isDestroyed && !isLoading && !isListening) {
                startListening()
            }
        }, 600)
    }

    private fun onReply(requestId: Int, reply: String, askNameNext: Boolean) {
        if (requestId != activeRequestId) return
        statusUpdateRunnable?.let { mainHandler.removeCallbacks(it) }
        statusUpdateRunnable = null
        mainHandler.removeCallbacks(streamUiRunnable)
        streamUpdateScheduled = false
        pendingStreamText = null
        removeTyping()
        if (streamingUiIndex in uiMessages.indices) {
            val old = uiMessages[streamingUiIndex]
            val updated = old.copy(text = reply, isTyping = false)
            uiMessages[streamingUiIndex] = updated
            if (streamingStoreIndex in ChatStore.messages.indices) {
                ChatStore.messages[streamingStoreIndex] = updated
            }
            adapter.notifyItemChanged(streamingUiIndex)
            scrollToBottom()
        } else {
            appendMessage(ChatMessage(ChatStore.ROLE_MODEL, reply))
        }
        streamingUiIndex = -1
        streamingStoreIndex = -1
        lastStreamText = ""
        setLoading(false)
        if (askNameNext) {
            ChatStore.awaitingName = true
        }
        speak(reply)
    }

    private fun onFailure(requestId: Int, message: String) {
        if (requestId != activeRequestId) return
        statusUpdateRunnable?.let { mainHandler.removeCallbacks(it) }
        statusUpdateRunnable = null
        mainHandler.removeCallbacks(streamUiRunnable)
        streamUpdateScheduled = false
        pendingStreamText = null
        removeTyping()
        if (streamingUiIndex in uiMessages.indices) {
            uiMessages.removeAt(streamingUiIndex)
            adapter.notifyItemRemoved(streamingUiIndex)
        }
        if (streamingStoreIndex in ChatStore.messages.indices) {
            ChatStore.messages.removeAt(streamingStoreIndex)
        }
        streamingUiIndex = -1
        streamingStoreIndex = -1
        lastStreamText = ""
        setLoading(false)
        appendMessage(ChatMessage(ChatStore.ROLE_MODEL, "⚠️ $message", isError = true))
    }

    private fun setLoading(loading: Boolean) {
        isLoading = loading
        sendButton.isEnabled = !loading
        micButton.isEnabled = !loading
        sendButton.alpha = if (loading) 0.45f else 1f
        micButton.alpha = if (loading) 0.45f else 1f
        statusUpdateRunnable?.let { mainHandler.removeCallbacks(it) }
        statusUpdateRunnable = null
        if (loading) {
            showStatus(
                "⚡ SWER-AI yozmoqda...",
                ContextCompat.getColor(this, R.color.muted)
            )
            val runnable = Runnable {
                if (isLoading) {
                    val model = GeminiClient.currentModel.ifEmpty { AiService.currentModel }
                    val text = if (model.isNotEmpty()) {
                        "javob kutilmoqda... (model: $model)"
                    } else {
                        "javob kutilmoqda..."
                    }
                    showStatus(
                        text,
                        ContextCompat.getColor(this@MainActivity, R.color.muted)
                    )
                }
            }
            statusUpdateRunnable = runnable
            mainHandler.postDelayed(runnable, 3000)
        } else if (!isListening) {
            hideStatus()
        }
    }

    private fun showStatus(text: String, color: Int) {
        statusText.text = text
        statusText.setTextColor(color)
        statusText.visibility = View.VISIBLE
    }

    private fun hideStatus() {
        statusText.visibility = View.GONE
    }

    private fun hideKeyboard() {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(inputEdit.windowToken, 0)
    }

    private fun onMicClick() {
        if (isLoading) return
        if (isListening) {
            stopListening()
            return
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_RECORD_AUDIO)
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
        if (requestCode == REQUEST_RECORD_AUDIO) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                startListening()
            } else {
                Toast.makeText(
                    this,
                    "Mikrofon uchun ruxsat berilmadi. Matnni yozib yuborishingiz mumkin.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun startMicPulse() {
        stopMicPulse()
        micPulse = ObjectAnimator.ofFloat(micButton, View.ALPHA, 1f, 0.4f).apply {
            duration = 550
            repeatCount = ObjectAnimator.INFINITE
            repeatMode = ObjectAnimator.REVERSE
            start()
        }
    }

    private fun stopMicPulse() {
        micPulse?.cancel()
        micPulse = null
        micButton.alpha = 1f
    }

    private fun startListening() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            Toast.makeText(
                this,
                "Bu qurilmada nutqni aniqlash xizmati mavjud emas. Matnni yozib yuboring.",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        tts?.stop()
        pendingSpeech = null

        if (speechRecognizer == null) {
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
                setRecognitionListener(recognitionListener)
            }
        }

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "uz-UZ")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "uz-UZ")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, this@MainActivity.packageName)
        }

        try {
            speechRecognizer?.startListening(intent)
            isListening = true
            micButton.setBackgroundResource(R.drawable.bg_mic_button_active)
            micButton.setImageResource(R.drawable.ic_stop)
            micButton.imageTintList = ColorStateList.valueOf(Color.WHITE)
            micButton.contentDescription = "Ovoz yozishni to'xtatish"
            startMicPulse()
            showStatus(
                "🎤 Tinglayapman... gapiring",
                ContextCompat.getColor(this, R.color.accent_2)
            )
        } catch (e: Exception) {
            isListening = false
            stopListeningUi()
            Toast.makeText(
                this,
                "Nutqni aniqlashni boshlab bo'lmadi. Qayta urinib ko'ring.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun stopListening() {
        try {
            speechRecognizer?.cancel()
        } catch (_: Exception) {
        }
        stopListeningUi()
    }

    private fun stopListeningUi() {
        isListening = false
        stopMicPulse()
        micButton.setBackgroundResource(R.drawable.bg_mic_button)
        micButton.setImageResource(R.drawable.ic_mic)
        micButton.imageTintList = ColorStateList.valueOf(ContextCompat.getColor(this, R.color.text))
        micButton.contentDescription = "Ovoz bilan yozish"
        if (isLoading) {
            showStatus(
                "⚡ SWER-AI yozmoqda...",
                ContextCompat.getColor(this, R.color.muted)
            )
        } else {
            hideStatus()
        }
    }

    companion object {
        private const val REQUEST_RECORD_AUDIO = 1001
        private const val REQUEST_CALL_PHONE = 1002
        private const val REQUEST_SEND_SMS = 1003
        const val EXTRA_VOICE_START = "voice_start"
        const val EXTRA_VOICE_TEXT = "voice_text"
        private const val LOG_TAG = "SWER-AI"
    }
}
