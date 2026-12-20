package com.swerai.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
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
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

class SettingsActivity : AppCompatActivity() {

    private lateinit var apiKeyEdit: EditText
    private lateinit var modelEdit: EditText
    private lateinit var voiceGemini: RadioButton
    private lateinit var voicePhone: RadioButton
    private lateinit var showKeyCheck: CheckBox
    private lateinit var saveButton: TextView
    private lateinit var clearButton: TextView
    private lateinit var backButton: ImageButton
    private lateinit var openKeySiteButton: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        apiKeyEdit = findViewById(R.id.apiKeyEdit)
        modelEdit = findViewById(R.id.modelEdit)
        voiceGemini = findViewById(R.id.voiceGemini)
        voicePhone = findViewById(R.id.voicePhone)
        showKeyCheck = findViewById(R.id.showKeyCheck)
        saveButton = findViewById(R.id.saveButton)
        clearButton = findViewById(R.id.clearButton)
        backButton = findViewById(R.id.backButton)
        openKeySiteButton = findViewById(R.id.openKeySiteButton)

        apiKeyEdit.setText(Prefs.getApiKey(this))
        apiKeyEdit.setSelection(apiKeyEdit.text.length)
        modelEdit.setText(Prefs.getModel(this))
        if (Prefs.getVoiceMode(this) == Prefs.VOICE_PHONE) {
            voicePhone.isChecked = true
        } else {
            voiceGemini.isChecked = true
        }
        refreshClearButton()

        backButton.setOnClickListener { finish() }
        saveButton.setOnClickListener { saveKey() }
        clearButton.setOnClickListener { confirmClearKey() }
        openKeySiteButton.setOnClickListener { openKeySite() }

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
        val key = apiKeyEdit.text.toString().trim()
        if (key.isEmpty()) {
            apiKeyEdit.error = "Gemini API kalitini kiriting"
            apiKeyEdit.requestFocus()
            return
        }
        if (key.any { it.isWhitespace() }) {
            apiKeyEdit.error = "Kalitda bo'sh joy bo'lmasligi kerak"
            apiKeyEdit.requestFocus()
            return
        }
        val model = modelEdit.text.toString().trim()
        if (model.any { it.isWhitespace() }) {
            modelEdit.error = "Model nomida bo'sh joy bo'lmasligi kerak"
            modelEdit.requestFocus()
            return
        }
        Prefs.setApiKey(this, key)
        Prefs.setModel(this, model)
        Prefs.setVoiceMode(
            this,
            if (voicePhone.isChecked) Prefs.VOICE_PHONE else Prefs.VOICE_GEMINI
        )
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
}
