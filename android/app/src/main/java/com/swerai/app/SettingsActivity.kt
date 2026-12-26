package com.swerai.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.text.method.PasswordTransformationMethod
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageButton
import android.widget.RadioButton
import android.widget.TextView
import android.widget.Toast
import android.content.pm.PackageManager
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.util.Locale
import java.util.concurrent.Executors

class SettingsActivity : AppCompatActivity() {

    private lateinit var apiKeyEdit: EditText
    private lateinit var openaiKeyEdit: EditText
    private lateinit var deepseekKeyEdit: EditText
    private lateinit var claudeKeyEdit: EditText
    private lateinit var openrouterKeyEdit: EditText
    private lateinit var groqKeyEdit: EditText
    private lateinit var providerGemini: RadioButton
    private lateinit var providerOpenAi: RadioButton
    private lateinit var providerDeepSeek: RadioButton
    private lateinit var providerClaude: RadioButton
    private lateinit var providerOpenRouter: RadioButton
    private lateinit var providerGroq: RadioButton
    private lateinit var modelEdit: EditText
    private lateinit var voiceGemini: RadioButton
    private lateinit var voicePhone: RadioButton
    private lateinit var voiceKore: RadioButton
    private lateinit var voicePuck: RadioButton
    private lateinit var voiceCharon: RadioButton
    private lateinit var voiceAoede: RadioButton
    private lateinit var currentVoiceText: TextView
    private lateinit var testVoiceButton: TextView
    private lateinit var voiceTestResult: TextView
    private lateinit var showKeyCheck: CheckBox
    private lateinit var saveButton: TextView
    private lateinit var clearButton: TextView
    private lateinit var backButton: ImageButton
    private lateinit var openKeySiteButton: TextView
    private lateinit var wakeWordCheck: CheckBox
    private lateinit var continuousVoiceCheck: CheckBox
    private lateinit var accessibilityButton: TextView

    private val mainHandler = Handler(Looper.getMainLooper())
    private val testExecutor = Executors.newSingleThreadExecutor()
    private var testTts: TextToSpeech? = null
    private var testTtsReady = false
    private var pendingPhoneTest: String? = null

    @Volatile
    private var testToken = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        apiKeyEdit = findViewById(R.id.apiKeyEdit)
        openaiKeyEdit = findViewById(R.id.openaiKeyEdit)
        deepseekKeyEdit = findViewById(R.id.deepseekKeyEdit)
        claudeKeyEdit = findViewById(R.id.claudeKeyEdit)
        openrouterKeyEdit = findViewById(R.id.openrouterKeyEdit)
        groqKeyEdit = findViewById(R.id.groqKeyEdit)
        providerGemini = findViewById(R.id.providerGemini)
        providerOpenAi = findViewById(R.id.providerOpenAi)
        providerDeepSeek = findViewById(R.id.providerDeepSeek)
        providerClaude = findViewById(R.id.providerClaude)
        providerOpenRouter = findViewById(R.id.providerOpenRouter)
        providerGroq = findViewById(R.id.providerGroq)
        modelEdit = findViewById(R.id.modelEdit)
        voiceGemini = findViewById(R.id.voiceGemini)
        voicePhone = findViewById(R.id.voicePhone)
        voiceKore = findViewById(R.id.voiceKore)
        voicePuck = findViewById(R.id.voicePuck)
        voiceCharon = findViewById(R.id.voiceCharon)
        voiceAoede = findViewById(R.id.voiceAoede)
        currentVoiceText = findViewById(R.id.currentVoiceText)
        testVoiceButton = findViewById(R.id.testVoiceButton)
        voiceTestResult = findViewById(R.id.voiceTestResult)
        showKeyCheck = findViewById(R.id.showKeyCheck)
        saveButton = findViewById(R.id.saveButton)
        clearButton = findViewById(R.id.clearButton)
        backButton = findViewById(R.id.backButton)
        openKeySiteButton = findViewById(R.id.openKeySiteButton)
        wakeWordCheck = findViewById(R.id.wakeWordCheck)
        continuousVoiceCheck = findViewById(R.id.continuousVoiceCheck)
        accessibilityButton = findViewById(R.id.accessibilityButton)

        apiKeyEdit.setText(Prefs.getApiKey(this))
        apiKeyEdit.setSelection(apiKeyEdit.text.length)
        openaiKeyEdit.setText(Prefs.getApiKeyFor(this, Prefs.PROVIDER_OPENAI))
        deepseekKeyEdit.setText(Prefs.getApiKeyFor(this, Prefs.PROVIDER_DEEPSEEK))
        claudeKeyEdit.setText(Prefs.getApiKeyFor(this, Prefs.PROVIDER_CLAUDE))
        openrouterKeyEdit.setText(Prefs.getApiKeyFor(this, Prefs.PROVIDER_OPENROUTER))
        groqKeyEdit.setText(Prefs.getApiKeyFor(this, Prefs.PROVIDER_GROQ))
        val currentProvider = Prefs.getProvider(this)
        when (currentProvider) {
            Prefs.PROVIDER_OPENAI -> providerOpenAi.isChecked = true
            Prefs.PROVIDER_DEEPSEEK -> providerDeepSeek.isChecked = true
            Prefs.PROVIDER_CLAUDE -> providerClaude.isChecked = true
            Prefs.PROVIDER_OPENROUTER -> providerOpenRouter.isChecked = true
            Prefs.PROVIDER_GROQ -> providerGroq.isChecked = true
            else -> providerGemini.isChecked = true
        }
        modelEdit.setText(Prefs.getModelFor(this, currentProvider))
        if (Prefs.getVoiceMode(this) == Prefs.VOICE_PHONE) {
            voicePhone.isChecked = true
        } else {
            voiceGemini.isChecked = true
        }
        selectVoice(GeminiTts.normalizeVoice(Prefs.getTtsVoice(this)))
        refreshCurrentVoiceText()
        refreshClearButton()

        wakeWordCheck.isChecked = Prefs.isWakeWordEnabled(this)
        continuousVoiceCheck.isChecked = Prefs.isContinuousVoice(this)

        wakeWordCheck.setOnCheckedChangeListener { _, checked ->
            Prefs.setWakeWordEnabled(this, checked)
            if (checked) {
                if (ContextCompat.checkSelfPermission(
                        this,
                        android.Manifest.permission.RECORD_AUDIO
                    ) != PackageManager.PERMISSION_GRANTED
                ) {
                    ActivityCompat.requestPermissions(
                        this,
                        arrayOf(android.Manifest.permission.RECORD_AUDIO),
                        2001
                    )
                } else {
                    WakeWordService.start(this)
                    Toast.makeText(this, "\"SWER\" so'zini kutyapman", Toast.LENGTH_SHORT).show()
                }
            } else {
                WakeWordService.stop(this)
            }
        }

        continuousVoiceCheck.setOnCheckedChangeListener { _, checked ->
            Prefs.setContinuousVoice(this, checked)
        }

        accessibilityButton.setOnClickListener {
            try {
                startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS))
            } catch (_: Exception) {
            }
        }

        backButton.setOnClickListener { finish() }
        saveButton.setOnClickListener { saveKey() }
        clearButton.setOnClickListener { confirmClearKey() }
        openKeySiteButton.setOnClickListener { openKeySite() }
        testVoiceButton.setOnClickListener { testVoice() }
        val voiceModeListener = View.OnClickListener {
            Prefs.setVoiceMode(
                this,
                if (voicePhone.isChecked) Prefs.VOICE_PHONE else Prefs.VOICE_GEMINI
            )
            refreshCurrentVoiceText()
        }
        voiceGemini.setOnClickListener(voiceModeListener)
        voicePhone.setOnClickListener(voiceModeListener)
        val voicePickListener = View.OnClickListener { refreshCurrentVoiceText() }
        for (button in listOf(voiceKore, voicePuck, voiceCharon, voiceAoede)) {
            button.setOnClickListener(voicePickListener)
        }

        val providerListener = View.OnClickListener {
            modelEdit.setText(Prefs.getModelFor(this, selectedProvider()))
        }
        for (rb in listOf(providerGemini, providerOpenAi, providerDeepSeek, providerClaude, providerOpenRouter, providerGroq)) {
            rb.setOnClickListener(providerListener)
        }

        apiKeyEdit.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                saveKey()
                true
            } else {
                false
            }
        }

        modelEdit.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                saveKey()
                true
            } else {
                false
            }
        }

        showKeyCheck.setOnCheckedChangeListener { _, isChecked ->
            val selection = apiKeyEdit.selectionEnd.coerceIn(0, apiKeyEdit.text.length)
            apiKeyEdit.transformationMethod =
                if (isChecked) null else PasswordTransformationMethod.getInstance()
            apiKeyEdit.setSelection(selection)
        }
    }

    private fun saveKey() {
        val selectedProvider = selectedProvider()
        val geminiKey = apiKeyEdit.text.toString().trim()
        val openaiKey = openaiKeyEdit.text.toString().trim()
        val deepseekKey = deepseekKeyEdit.text.toString().trim()
        val claudeKey = claudeKeyEdit.text.toString().trim()
        val openrouterKey = openrouterKeyEdit.text.toString().trim()
        val groqKey = groqKeyEdit.text.toString().trim()
        val model = modelEdit.text.toString().trim()
        if (model.any { it.isWhitespace() }) {
            modelEdit.error = "Model nomida bo'sh joy bo'lmasligi kerak"
            modelEdit.requestFocus()
            return
        }
        Prefs.setApiKey(this, geminiKey)
        Prefs.setApiKeyFor(this, Prefs.PROVIDER_OPENAI, openaiKey)
        Prefs.setApiKeyFor(this, Prefs.PROVIDER_DEEPSEEK, deepseekKey)
        Prefs.setApiKeyFor(this, Prefs.PROVIDER_CLAUDE, claudeKey)
        Prefs.setApiKeyFor(this, Prefs.PROVIDER_OPENROUTER, openrouterKey)
        Prefs.setApiKeyFor(this, Prefs.PROVIDER_GROQ, groqKey)
        Prefs.setProvider(this, selectedProvider)
        Prefs.setModelFor(this, selectedProvider, model)
        Prefs.setVoiceMode(
            this,
            if (voicePhone.isChecked) Prefs.VOICE_PHONE else Prefs.VOICE_GEMINI
        )
        Prefs.setTtsVoice(this, selectedVoice())
        hideKeyboard()
        Toast.makeText(this, "Kalit saqlandi ✅", Toast.LENGTH_SHORT).show()
        setResult(RESULT_OK)
        finish()
    }

    private fun confirmClearKey() {
        if (Prefs.getApiKey(this).isEmpty()) {
            refreshClearButton()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Kalitni o'chirish")
            .setMessage("Gemini API kaliti telefondan o'chiriladi. Davom etamizmi?")
            .setPositiveButton("O'chirish") { _, _ ->
                Prefs.clearApiKey(this)
                apiKeyEdit.setText("")
                refreshClearButton()
                Toast.makeText(this, "Kalit o'chirildi", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Bekor qilish", null)
            .show()
    }

    private fun refreshClearButton() {
        clearButton.visibility =
            if (Prefs.getApiKey(this).isEmpty()) View.GONE else View.VISIBLE
    }

    private fun openKeySite() {
        try {
            startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/app/apikey"))
            )
        } catch (e: Exception) {
            Toast.makeText(
                this,
                "Brauzer topilmadi. Manzil: aistudio.google.com/app/apikey",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun hideKeyboard() {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(apiKeyEdit.windowToken, 0)
    }

    // ----- Voice selection and voice test ---------------------------------

    private fun selectVoice(voice: String) {
        when (GeminiTts.normalizeVoice(voice)) {
            "Puck" -> voicePuck.isChecked = true
            "Charon" -> voiceCharon.isChecked = true
            "Aoede" -> voiceAoede.isChecked = true
            else -> voiceKore.isChecked = true
        }
    }

    private fun selectedProvider(): String = when {
        providerOpenAi.isChecked -> Prefs.PROVIDER_OPENAI
        providerDeepSeek.isChecked -> Prefs.PROVIDER_DEEPSEEK
        providerClaude.isChecked -> Prefs.PROVIDER_CLAUDE
        providerOpenRouter.isChecked -> Prefs.PROVIDER_OPENROUTER
        providerGroq.isChecked -> Prefs.PROVIDER_GROQ
        else -> Prefs.PROVIDER_GEMINI
    }

    private fun selectedVoice(): String = when {
        voicePuck.isChecked -> "Puck"
        voiceCharon.isChecked -> "Charon"
        voiceAoede.isChecked -> "Aoede"
        else -> GeminiTts.DEFAULT_VOICE
    }

    private fun refreshCurrentVoiceText() {
        val phoneMode = voicePhone.isChecked
        val model = Prefs.getTtsModel(this)
        currentVoiceText.text = if (phoneMode) {
            "Hozirgi ovoz: Telefon (qurilma ovozi)"
        } else {
            val modelText = if (model.isBlank()) {
                "hali aniqlanmagan — «Ovozni sinab ko'r» bosing"
            } else {
                model
            }
            "Hozirgi ovoz: Gemini • ovoz: ${selectedVoice()} • model: $modelText"
        }
    }

    private fun resetTestButton() {
        testVoiceButton.isEnabled = true
        testVoiceButton.alpha = 1f
        testVoiceButton.text = "🔊 Ovozni sinab ko'r"
    }

    private fun cancelVoiceTest() {
        testToken++
        pendingPhoneTest = null
        try {
            testTts?.stop()
        } catch (_: Exception) {
            // Ignore.
        }
        resetTestButton()
    }

    private fun testVoice() {
        cancelVoiceTest()
        val token = testToken
        val voice = selectedVoice()
        Prefs.setTtsVoice(this, voice)
        val mode = if (voicePhone.isChecked) Prefs.VOICE_PHONE else Prefs.VOICE_GEMINI
        val key = apiKeyEdit.text.toString().trim().ifEmpty { Prefs.getApiKey(this) }
        voiceTestResult.visibility = View.VISIBLE
        voiceTestResult.text = "⏳ Ovoz sinab ko'rilmoqda..."
        testVoiceButton.isEnabled = false
        testVoiceButton.alpha = 0.5f
        testVoiceButton.text = "⏳ Sinayapman..."
        val sample = "Salom! Men SWER-AI man. Ovozim sizga yoqadi degan umiddaman."
        if (mode == Prefs.VOICE_PHONE) {
            runPhoneTest(sample, token)
            return
        }
        if (key.isEmpty()) {
            voiceTestResult.text = "❌ Gemini kaliti kiritilmagan.\nAvval API kalitni kiriting yoki «Ovoz: Telefon» ni tanlang."
            resetTestButton()
            return
        }
        runGeminiTest(key, voice, sample, token)
    }

    private fun runGeminiTest(key: String, voice: String, sample: String, token: Int) {
        testExecutor.execute {
            try {
                val result = GeminiTts.synthesize(key, sample, voice, Prefs.getTtsModel(this))
                Prefs.setTtsModel(this, result.model)
                if (token != testToken) return@execute
                val rate = result.audio.sampleRate
                mainHandler.post {
                    if (token != testToken) return@post
                    voiceTestResult.text =
                        "✅ Gemini ovozi ishladi.\nModel: ${result.model}\nOvoz: ${result.voice}\n" +
                            "Format: 16-bit PCM, $rate Hz"
                    refreshCurrentVoiceText()
                }
                GeminiTts.play(result.audio) { token != testToken }
                if (token != testToken) return@execute
                mainHandler.post { if (token == testToken) resetTestButton() }
            } catch (e: Exception) {
                if (token != testToken) return@execute
                mainHandler.post {
                    if (token != testToken) return@post
                    val reason = (e.message ?: "noma'lum xato").replace(Regex("\\s+"), " ").trim()
                    voiceTestResult.text = if (reason == GeminiTts.TTS_QUOTA_MESSAGE) {
                        "❌ $reason"
                    } else {
                        "❌ Gemini TTS ishlamadi (ovoz: $voice).\nSabab: $reason\n" +
                            "Ilova telefon ovoziga o'tadi, lekin Gemini ovozi hozir ishlamayapti."
                    }
                    resetTestButton()
                }
            }
        }
    }

    private fun runPhoneTest(sample: String, token: Int) {
        val engine = testTts
        if (engine != null && testTtsReady) {
            speakPhone(engine, sample, token)
            return
        }
        pendingPhoneTest = sample
        testTts = TextToSpeech(this) { status ->
            testTtsReady = status == TextToSpeech.SUCCESS
            val pending = pendingPhoneTest
            pendingPhoneTest = null
            if (testTtsReady && pending != null && token == testToken) {
                val readyEngine = testTts
                if (readyEngine != null) {
                    configurePhoneVoice(readyEngine)
                    speakPhone(readyEngine, pending, token)
                }
            } else if (!testTtsReady && token == testToken) {
                voiceTestResult.text = "❌ Telefon ovozi ishlamadi (TTS xizmati topilmadi)."
                resetTestButton()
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

    private fun speakPhone(engine: TextToSpeech, text: String, token: Int) {
        var ok = false
        try {
            ok = engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "swer-ai-test-" + System.nanoTime()) != TextToSpeech.ERROR
            if (!ok) {
                engine.language = Locale.getDefault()
                ok = engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "swer-ai-test2-" + System.nanoTime()) != TextToSpeech.ERROR
            }
        } catch (_: Exception) {
            ok = false
        }
        if (token != testToken) return
        if (ok) {
            voiceTestResult.text = "✅ Telefon ovozi ishladi.\nOvoz: qurilmaning matnni ovozga aylantirish xizmati."
        } else {
            voiceTestResult.text = "❌ Telefon ovozi ishlamadi.\nTelefon sozlamalarida matnni ovozga aylantirish xizmatini tekshiring."
        }
        resetTestButton()
    }

    override fun onResume() {
        super.onResume()
        // Self-heal: if the setting is on but the listener is not running, start it.
        if (Prefs.isWakeWordEnabled(this) && ContextCompat.checkSelfPermission(
                this,
                android.Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            WakeWordService.start(this)
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 2001) {
            val granted = grantResults.isNotEmpty() &&
                grantResults[0] == PackageManager.PERMISSION_GRANTED
            if (granted) {
                WakeWordService.start(this)
                Toast.makeText(this, "\"SWER\" so'zini kutyapman", Toast.LENGTH_SHORT).show()
            } else {
                Prefs.setWakeWordEnabled(this, false)
                wakeWordCheck.isChecked = false
                Toast.makeText(this, "Mikrofon ruxsati kerak", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onDestroy() {
        cancelVoiceTest()
        testExecutor.shutdownNow()
        try {
            testTts?.stop()
            testTts?.shutdown()
        } catch (_: Exception) {
            // Ignore.
        }
        testTts = null
        mainHandler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
