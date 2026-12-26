package com.swerai.app

import android.provider.AlarmClock
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Always-on background listener for the wake word "SWER".
 *
 * When it hears "SWER" it listens for one spoken command and runs it right
 * there, without opening the app: opening an app, the time, music, an alarm.
 * Commands it cannot run silently (weather, calls, messages, screen text,
 * general questions) are handed to MainActivity together with the spoken
 * text, so the chat answers them as usual.
 */
class WakeWordService : Service() {

    companion object {
        private const val CHANNEL_ID = "swer_wake_word"
        private const val NOTIFICATION_ID = 77
        private val WAKE_WORDS = listOf(
            "swer", "swerai", "sweray", "sver", "swar", "svar", "suer", "sweer", "swear",
            "sware", "swere", "sweir", "sever", "sewer", "svir", "esver", "aswer", "swaer"
        )

        private const val MODE_WAKE = 0
        private const val MODE_COMMAND = 1

        @Volatile
        private var instance: WakeWordService? = null

        fun start(context: Context) {
            val intent = Intent(context, WakeWordService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, WakeWordService::class.java))
        }

        /** True while the background listener is alive. */
        fun isRunning(): Boolean {
            val svc = instance ?: return false
            return !svc.stopped
        }

        /** Called when MainActivity comes to the front: the screen's own mic takes over. */
        fun pauseForMain() {
            instance?.pauseLoop()
        }

        /** Called when MainActivity leaves the front: listen for "SWER" again. */
        fun resumeAfterMain() {
            instance?.resumeLoop()
        }

        fun containsWakeWord(text: String): Boolean {
            return wakeWordEndIndex(text) >= 0
        }

        /** Words after the wake word: "swer instagram och" -> "instagram och". */
        fun commandAfterWakeWord(text: String): String {
            val parts = text.split(Regex("\\s+")).filter { it.isNotBlank() }
            val index = wakeWordEndIndex(text)
            if (index < 0 || index >= parts.size) return ""
            return parts.drop(index).joinToString(" ").trim()
        }

        /** Index right after the wake word, or -1 when it is not there. */
        private fun wakeWordEndIndex(text: String): Int {
            val parts = text.split(Regex("\\s+")).filter { it.isNotBlank() }
            for ((i, part) in parts.withIndex()) {
                val n = CommandRouter.normalize(part)
                if (n.isEmpty()) continue
                if (n == "swer" || WAKE_WORDS.any { n == it || n.startsWith(it) } || looksLikeSwer(n) || looksLikeWakeSound(n)) {
                    // "SWER-AI" and "SWERAI" are one word, so it ends after it.
                    return i + 1
                }
            }
            return -1
        }

        /** Speech engines rarely spell "SWER" the same way; any short "sw"/"sv" word counts. */
        private fun looksLikeWakeSound(word: String): Boolean {
            if (word.length !in 3..8) return false
            if (word.any { it !in 'a'..'z' }) return false
            if (word.startsWith("sw") || word.startsWith("sv")) return true
            if (word.startsWith("esw") || word.startsWith("esv")) return true
            return false
        }

        /** A short word one typo away from "swer", as speech engines often return. */
        private fun looksLikeSwer(word: String): Boolean {
            if (word.length !in 3..6) return false
            if (word.any { it !in 'a'..'z' }) return false
            if (!word.startsWith("s")) return false
            return editDistance(word, "swer") <= 1
        }

        private fun editDistance(a: String, b: String): Int {
            val dp = IntArray(b.length + 1) { it }
            for (i in 1..a.length) {
                var prev = dp[0]
                dp[0] = i
                for (j in 1..b.length) {
                    val tmp = dp[j]
                    val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                    dp[j] = minOf(dp[j] + 1, dp[j - 1] + 1, prev + cost)
                    prev = tmp
                }
            }
            return dp[b.length]
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()
    private var recognizer: SpeechRecognizer? = null
    private var listening = false
    private var stopped = false
    private var pausedForMain = false
    private var mode = MODE_WAKE
    private var wakeHeard = false
    private var commandRetries = 0
    private var speechToken = 0
    private var speaking = false
    private var commandLangOverride: String? = null

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var pendingPhoneSpeech: String? = null

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEvent(eventType: Int, params: Bundle?) {}
        override fun onEndOfSpeech() {}

        override fun onPartialResults(partialResults: Bundle?) {
            val text = partialResults
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                .orEmpty()
            if (text.isNotBlank()) setStatus("Eshitdim: $text")
            if (mode == MODE_WAKE) handleWakeText(text, final = false)
        }

        override fun onResults(results: Bundle?) {
            listening = false
            val text = results
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                .orEmpty()
            setStatus(if (text.isBlank()) "Tinglayapman..." else "Eshitdim: $text")
            if (mode == MODE_COMMAND) {
                if (text.isNotBlank()) {
                    commandRetries = 0
                    executeCommand(text, viaWakeWord = false)
                } else {
                    enterCommandMode()
                }
                return
            }
            if (containsWakeWord(text)) {
                handleWakeText(text, final = true)
            } else if (wakeHeard) {
                // The wake word came in a partial result and the command in the final one.
                wakeHeard = false
                commandRetries = 0
                if (text.isNotBlank()) executeCommand(text, viaWakeWord = true) else enterCommandMode()
            } else {
                restartSoon(400)
            }
        }

        override fun onError(error: Int) {
            listening = false
            setStatus("Tinglayapman... (xato $error)")
            if (mode == MODE_COMMAND) {
                // Silence or a network hiccup while waiting for the command.
                if (error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
                    error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE
                ) {
                    commandLangOverride = "en-US"
                    mode = MODE_WAKE
                    restartSoon(300)
                } else if (error == SpeechRecognizer.ERROR_NO_MATCH ||
                    error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
                ) {
                    commandRetries++
                    if (commandRetries <= 1) {
                        enterCommandMode()
                    } else {
                        commandRetries = 0
                        mode = MODE_WAKE
                        restartSoon(500)
                    }
                } else if (error == SpeechRecognizer.ERROR_CLIENT ||
                    error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY
                ) {
                    restartSoon(900)
                } else {
                    mode = MODE_WAKE
                    restartSoon(1200)
                }
                return
            }
            if (error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
                error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE
            ) {
                // The device has no recognizer for that language: try English.
                commandLangOverride = "en-US"
                restartSoon(600)
                return
            }
            restartSoon(if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) 1500 else 1000)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            Prefs.setWakeWordEnabled(this, false)
            stopSelf()
            return
        }
        initPhoneTts()
        startForegroundCompat()
        pausedForMain = false
        startLoop()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!listening && !pausedForMain && !speaking) startLoop()
        return START_STICKY
    }

    override fun onDestroy() {
        stopped = true
        listening = false
        instance = null
        speechToken++
        mainHandler.removeCallbacksAndMessages(null)
        try {
            recognizer?.cancel()
            recognizer?.destroy()
        } catch (_: Exception) {
        }
        recognizer = null
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {
        }
        tts = null
        executor.shutdownNow()
        super.onDestroy()
    }

    // ----- Activity handoff ------------------------------------------------

    private fun pauseLoop() {
        pausedForMain = true
        listening = false
        mode = MODE_WAKE
        mainHandler.removeCallbacksAndMessages(null)
        try {
            recognizer?.cancel()
        } catch (_: Exception) {
        }
    }

    private fun resumeLoop() {
        pausedForMain = false
        if (stopped || speaking || listening) return
        mode = MODE_WAKE
        restartSoon(300)
    }

    // ----- Notification ----------------------------------------------------

    private fun startForegroundCompat() {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.wake_word_service_label),
                NotificationManager.IMPORTANCE_LOW
            )
            channel.setShowBadge(false)
            manager?.createNotificationChannel(channel)
        }
        val openIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("SWER-AI")
            .setContentText("\"SWER\" so'zini kutyapman")
            .setSmallIcon(R.drawable.ic_launcher)
            .setOngoing(true)
            .setContentIntent(pending)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    // ----- Status shown in the foreground notification ----------------------

    private fun setStatus(text: String) {
        try {
            val manager = getSystemService(NotificationManager::class.java) ?: return
            val openIntent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val pending = PendingIntent.getActivity(
                this,
                0,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("SWER-AI")
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setSmallIcon(R.drawable.ic_launcher)
                .setOngoing(true)
                .setContentIntent(pending)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setOnlyAlertOnce(true)
                .build()
            manager.notify(NOTIFICATION_ID, notification)
        } catch (_: Exception) {
        }
    }

    // ----- Wake word listening ---------------------------------------------

    private fun startLoop() {
        if (stopped || pausedForMain || speaking) return
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            setStatus("Telefonda nutq tanish xizmati yo'q")
            stopSelf()
            return
        }
        if (recognizer == null) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
                setRecognitionListener(listener)
            }
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
        }
        try {
            recognizer?.startListening(intent)
            listening = true
            wakeHeard = false
            setStatus("Tinglayapman: \"SWER\" deng")
        } catch (_: Exception) {
            listening = false
            setStatus("Tinglashni boshlab bo'lmadi")
            restartSoon(2000)
        }
    }

    /** Restarts the mic after the recognizer has finished with it. */
    private fun restartLoop(delayMs: Long) {
        if (stopped || pausedForMain || speaking) return
        mainHandler.postDelayed({
            if (stopped || pausedForMain || speaking || listening) return@postDelayed
            try {
                recognizer?.cancel()
            } catch (_: Exception) {
            }
            mainHandler.postDelayed({
                if (!stopped && !pausedForMain && !speaking && !listening) startLoop()
            }, 150)
        }, delayMs)
    }

    private fun restartSoon(delayMs: Long) = restartLoop(delayMs)

    private fun cancelMic() {
        listening = false
        wakeHeard = false
        try {
            recognizer?.cancel()
        } catch (_: Exception) {
        }
    }

    private fun handleWakeText(text: String, final: Boolean) {
        if (text.isBlank()) return
        if (!containsWakeWord(text)) return
        wakeHeard = true
        val rest = commandAfterWakeWord(text)
        if (rest.isNotBlank()) {
            val action = CommandRouter.parse(rest)
            if (action != null) {
                cancelMic()
                commandRetries = 0
                executeCommand(rest, viaWakeWord = true)
                return
            }
            if (final) {
                cancelMic()
                commandRetries = 0
                executeCommand(rest, viaWakeWord = true)
                return
            }
            // The rest of the sentence is still coming; wait for it.
            return
        }
        if (!final) return
        enterCommandMode()
    }

    /** Listens for one command after the wake word. */
    private fun enterCommandMode() {
        if (stopped || pausedForMain || speaking) return
        cancelMic()
        mode = MODE_COMMAND
        beep()
        mainHandler.postDelayed({
            if (stopped || pausedForMain || speaking || mode != MODE_COMMAND) return@postDelayed
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, commandLanguage())
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1200)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 800)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
            }
            try {
                if (recognizer == null) {
                    recognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
                        setRecognitionListener(listener)
                    }
                }
                recognizer?.startListening(intent)
                listening = true
            } catch (_: Exception) {
                listening = false
                mode = MODE_WAKE
                restartSoon(1500)
            }
        }, 250)
    }

    private fun commandLanguage(): String {
        commandLangOverride?.let { return it }
        val loc = Locale.getDefault()
        return if (loc.language.equals("uz", true)) "en-US" else loc.toLanguageTag()
    }

    private fun beep() {
        try {
            val tone = ToneGenerator(AudioManager.STREAM_MUSIC, 70)
            tone.startTone(ToneGenerator.TONE_PROP_BEEP, 120)
            mainHandler.postDelayed({ try { tone.release() } catch (_: Exception) {} }, 300)
        } catch (_: Exception) {
        }
    }

    // ----- Running the command ---------------------------------------------

    private fun executeCommand(text: String, viaWakeWord: Boolean) {
        if (stopped) return
        cancelMic()
        mode = MODE_WAKE
        val action = CommandRouter.parse(text)
        when (action) {
            is CommandAction.OpenApp -> runOpenApp(action.query)
            CommandAction.Time -> {
                val cal = java.util.Calendar.getInstance()
                val hh = String.format(Locale.ROOT, "%02d", cal.get(java.util.Calendar.HOUR_OF_DAY))
                val mm = String.format(Locale.ROOT, "%02d", cal.get(java.util.Calendar.MINUTE))
                speakReply("Hozir soat $hh:$mm")
            }
            CommandAction.Music -> runOpenApp("musiqa")
            is CommandAction.Alarm -> runAlarm(text)
            CommandAction.StopListening -> {
                speakReply("Mayli, to'xtadim")
            }
            else -> openMainWithText(text)
        }
    }

    private fun runOpenApp(query: String) {
        speaking = true
        executor.execute {
            val app = resolveApp(query)
            if (app == null) {
                mainHandler.post {
                    speakReply("Bunday ilova topilmadi. Nomi aniq ayting.")
                }
                return@execute
            }
            val opened = AppFinder.open(this, app.packageName)
            mainHandler.post {
                if (opened) {
                    speakReply("Ochdim: ${app.label}")
                } else {
                    speakReply("${app.label} ilovasini ochib bo'lmadi.")
                }
            }
        }
    }

    private fun resolveApp(query: String): AppEntry? {
        AppFinder.find(this, query)?.let { return it }
        val key = Prefs.getApiKey(this)
        if (key.isEmpty() || !hasNetwork()) return null
        return try {
            val apps = AppFinder.installedApps(this)
            val labels = apps.map { it.label }.distinct().take(150)
            if (labels.isEmpty()) return null
            val pick = GeminiClient.generate(
                key,
                GeminiClient.buildAppPickPrompt(query, labels),
                listOf(ChatMessage(ChatStore.ROLE_USER, query))
            )
            GeminiClient.pickAppFromReply(pick, apps)
        } catch (_: Exception) {
            null
        }
    }

    private fun runAlarm(text: String) {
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
            val mins = Regex("(\\d{1,2})\\s*(daqiqa|minut)").find(clean.lowercase(Locale.ROOT))
                ?.groupValues?.get(1)?.toIntOrNull() ?: 0
            if (mins <= 0) {
                openMainWithText(text)
                return
            }
            val cal = java.util.Calendar.getInstance()
            cal.add(java.util.Calendar.MINUTE, mins)
            hour = cal.get(java.util.Calendar.HOUR_OF_DAY)
            minute = cal.get(java.util.Calendar.MINUTE)
        }
        if (hour !in 0..23) {
            openMainWithText(text)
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
            speakReply("Budilnikni qo'yib bo'lmadi.")
            return
        }
        val hh = String.format(Locale.ROOT, "%02d", hour)
        val mm = String.format(Locale.ROOT, "%02d", minute)
        speakReply("Eslatma qo'ydim: soat $hh:$mm")
    }

    private fun openMainWithText(text: String) {
        speaking = false
        pausedForMain = true
        try {
            val intent = Intent(this, MainActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
                putExtra(MainActivity.EXTRA_VOICE_TEXT, text)
            }
            startActivity(intent)
        } catch (_: Exception) {
            pausedForMain = false
            resumeLoop()
        }
    }

    private fun hasNetwork(): Boolean {
        return try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
                ?: return true
            @Suppress("DEPRECATION")
            cm.activeNetworkInfo?.isConnected == true
        } catch (_: Exception) {
            false
        }
    }

    // ----- Speaking the answer ---------------------------------------------

    private fun speakReply(text: String) {
        if (stopped) return
        val clean = text.replace(Regex("\\s+"), " ").trim()
        if (clean.isEmpty() || !Prefs.isTtsEnabled(this)) {
            finishSpeaking()
            return
        }
        speaking = true
        cancelMic()
        val token = ++speechToken
        // Safety net: never stay stuck in "speaking" if the engine goes quiet.
        mainHandler.postDelayed({
            if (token == speechToken && speaking) finishSpeaking()
        }, 15000)
        val apiKey = Prefs.getApiKey(this)
        if (Prefs.getVoiceMode(this) != Prefs.VOICE_PHONE && apiKey.isNotEmpty()) {
            val voice = Prefs.getTtsVoice(this)
            val savedModel = Prefs.getTtsModel(this)
            executor.execute {
                try {
                    val result = GeminiTts.synthesize(apiKey, clean, voice, savedModel)
                    Prefs.setTtsModel(this, result.model)
                    if (token != speechToken || stopped) return@execute
                    GeminiTts.play(result.audio) { token != speechToken || stopped }
                    if (token != speechToken || stopped) return@execute
                    mainHandler.post {
                        if (token == speechToken) finishSpeaking()
                    }
                } catch (_: Exception) {
                    if (token != speechToken || stopped) return@execute
                    mainHandler.post {
                        if (token == speechToken) speakWithPhone(clean)
                    }
                }
            }
            return
        }
        speakWithPhone(clean)
    }

    private fun initPhoneTts() {
        try {
            tts = TextToSpeech(this) { status ->
                ttsReady = status == TextToSpeech.SUCCESS
                if (ttsReady) {
                    val engine = tts
                    try {
                        val uz = Locale("uz", "UZ")
                        val res = engine?.isLanguageAvailable(uz) ?: TextToSpeech.LANG_NOT_SUPPORTED
                        if (res >= TextToSpeech.LANG_AVAILABLE) {
                            engine?.language = uz
                        } else {
                            engine?.language = Locale.getDefault()
                        }
                    } catch (_: Exception) {
                    }
                    try {
                        engine?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                            override fun onStart(utteranceId: String?) {}
                            override fun onDone(utteranceId: String?) {
                                mainHandler.post { finishSpeaking() }
                            }
                            @Deprecated("Deprecated in Java")
                            override fun onError(utteranceId: String?) {
                                mainHandler.post { finishSpeaking() }
                            }
                            override fun onError(utteranceId: String?, errorCode: Int) {
                                mainHandler.post { finishSpeaking() }
                            }
                        })
                    } catch (_: Exception) {
                    }
                    val pending = pendingPhoneSpeech
                    pendingPhoneSpeech = null
                    if (pending != null) speakWithPhone(pending)
                }
            }
        } catch (_: Exception) {
            tts = null
        }
    }

    private fun speakWithPhone(text: String) {
        val engine = tts
        if (engine == null || !ttsReady) {
            pendingPhoneSpeech = text
            return
        }
        val utterance = "swer-wake-" + System.nanoTime()
        var ok = false
        try {
            ok = engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, utterance) != TextToSpeech.ERROR
            if (!ok) {
                engine.language = Locale.getDefault()
                ok = engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, utterance) != TextToSpeech.ERROR
            }
        } catch (_: Exception) {
            ok = false
        }
        if (!ok) {
            mainHandler.postDelayed({ finishSpeaking() }, 1200)
        }
    }

    private fun finishSpeaking() {
        if (stopped) return
        speaking = false
        if (!pausedForMain) {
            mode = MODE_WAKE
            restartSoon(450)
        }
    }
}
