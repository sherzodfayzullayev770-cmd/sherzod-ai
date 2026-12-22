package com.swerai.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

/**
 * Settings screen: API key, provider, model, voice, and TTS toggle.
 *
 * Keys are stored only in SharedPreferences on this device. They are never
 * sent anywhere except directly to the chosen provider's API.
 */
class SettingsActivity : AppCompatActivity() {

    private lateinit var providerSpinner: Spinner
    private lateinit var apiKeyEdit: EditText
    private lateinit var modelEdit: EditText
    private lateinit var voiceSpinner: Spinner
    private lateinit var ttsToggle: CheckBox
    private lateinit var saveButton: Button
    private lateinit var cancelButton: Button
    private lateinit var userNameEdit: EditText
    private lateinit var keyHelpText: TextView

    private val providers = listOf(
        Prefs.PROVIDER_GEMINI,
        Prefs.PROVIDER_OPENAI,
        Prefs.PROVIDER_DEEPSEEK,
        Prefs.PROVIDER_CLAUDE,
        Prefs.PROVIDER_OPENROUTER,
        Prefs.PROVIDER_GROQ
    )

    private val providerLabels = mapOf(
        Prefs.PROVIDER_GEMINI to "Gemini",
        Prefs.PROVIDER_OPENAI to "OpenAI",
        Prefs.PROVIDER_DEEPSEEK to "DeepSeek",
        Prefs.PROVIDER_CLAUDE to "Claude",
        Prefs.PROVIDER_OPENROUTER to "OpenRouter",
        Prefs.PROVIDER_GROQ to "Groq"
    )

    private val voices = listOf(
        Prefs.VOICE_CHARON,
        Prefs.VOICE_PUCK,
        Prefs.VOICE_KORE,
        Prefs.VOICE_FENRIR,
        Prefs.VOICE_AOEDE,
        Prefs.VOICE_PHONE
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        bindViews()
        setupProviderSpinner()
        setupVoiceSpinner()
        loadValues()
        setupActions()
    }

    private fun bindViews() {
        providerSpinner = findViewById(R.id.providerSpinner)
        apiKeyEdit = findViewById(R.id.apiKeyEdit)
        modelEdit = findViewById(R.id.modelEdit)
        voiceSpinner = findViewById(R.id.voiceSpinner)
        ttsToggle = findViewById(R.id.ttsToggle)
        saveButton = findViewById(R.id.saveButton)
        cancelButton = findViewById(R.id.cancelButton)
        userNameEdit = findViewById(R.id.userNameEdit)
        keyHelpText = findViewById(R.id.keyHelpText)
    }

    private fun setupProviderSpinner() {
        val adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            providers.map { providerLabels[it] ?: it }
        )
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        providerSpinner.adapter = adapter
    }

    private fun setupVoiceSpinner() {
        val adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            voices.map { Prefs.voiceLabel(it) }
        )
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        voiceSpinner.adapter = adapter
    }

    private fun loadValues() {
        val provider = Prefs.getProvider(this)
        val index = providers.indexOf(provider).coerceAtLeast(0)
        providerSpinner.setSelection(index)
        apiKeyEdit.setText(Prefs.getApiKeyFor(this, provider))
        modelEdit.setText(Prefs.getModelFor(this, provider))
        val voice = Prefs.getTtsVoice(this)
        val voiceIndex = voices.indexOf(voice).coerceAtLeast(0)
        voiceSpinner.setSelection(voiceIndex)
        ttsToggle.isChecked = Prefs.isTtsEnabled(this)
        userNameEdit.setText(Prefs.getUserName(this))
        updateKeyHelp(provider)
    }

    private fun setupActions() {
        providerSpinner.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) {
                val provider = providers[position]
                apiKeyEdit.setText(Prefs.getApiKeyFor(this@SettingsActivity, provider))
                modelEdit.setText(Prefs.getModelFor(this@SettingsActivity, provider))
                updateKeyHelp(provider)
            }

            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
        }

        saveButton.setOnClickListener { save() }
        cancelButton.setOnClickListener { finish() }
        keyHelpText.setOnClickListener { openProviderKeyPage() }
    }

    private fun updateKeyHelp(provider: String) {
        keyHelpText.text = when (provider) {
            Prefs.PROVIDER_GEMINI -> "Gemini kalitini olish: aistudio.google.com/apikey"
            Prefs.PROVIDER_OPENAI -> "OpenAI kalitini olish: platform.openai.com/api-keys"
            Prefs.PROVIDER_DEEPSEEK -> "DeepSeek kalitini olish: platform.deepseek.com"
            Prefs.PROVIDER_CLAUDE -> "Claude kalitini olish: console.anthropic.com"
            Prefs.PROVIDER_OPENROUTER -> "OpenRouter kalitini olish: openrouter.ai/keys"
            Prefs.PROVIDER_GROQ -> "Groq kalitini olish: console.groq.com/keys"
            else -> ""
        }
    }

    private fun openProviderKeyPage() {
        val url = when (providers[providerSpinner.selectedItemPosition]) {
            Prefs.PROVIDER_GEMINI -> "https://aistudio.google.com/apikey"
            Prefs.PROVIDER_OPENAI -> "https://platform.openai.com/api-keys"
            Prefs.PROVIDER_DEEPSEEK -> "https://platform.deepseek.com"
            Prefs.PROVIDER_CLAUDE -> "https://console.anthropic.com"
            Prefs.PROVIDER_OPENROUTER -> "https://openrouter.ai/keys"
            Prefs.PROVIDER_GROQ -> "https://console.groq.com/keys"
            else -> null
        } ?: return
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }

    private fun save() {
        val provider = providers[providerSpinner.selectedItemPosition]
        val apiKey = apiKeyEdit.text.toString().trim()
        val model = modelEdit.text.toString().trim()
        val voice = voices[voiceSpinner.selectedItemPosition]
        val ttsEnabled = ttsToggle.isChecked
        val userName = userNameEdit.text.toString().trim()

        Prefs.setProvider(this, provider)
        Prefs.setApiKeyFor(this, provider, apiKey)
        Prefs.setModelFor(this, provider, model)
        Prefs.setTtsVoice(this, voice)
        Prefs.setTtsEnabled(this, ttsEnabled)
        Prefs.setUserName(this, userName)

        Toast.makeText(this, "Sozlamalar saqlandi", Toast.LENGTH_SHORT).show()
        finish()
    }
}
