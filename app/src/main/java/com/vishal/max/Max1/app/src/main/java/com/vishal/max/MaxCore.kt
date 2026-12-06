package com.vishal.max

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlin.math.abs

class MaxService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val handler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var isListeningActive = false
    private var isProcessing = false
    private var wakeWordOnlyMode = true

    companion object {
        const val CHANNEL_ID = "max_service_channel"
        const val NOTIFICATION_ID = 1001
        const val ACTION_STOP = "com.vishal.max.ACTION_STOP"
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification("Max तैयार है"))
        MaxBus.listening.value = true
        MaxBus.status.value = "'hello Max' बोलें या mic दबाएं"
        initAndStartListening()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        MaxBus.listening.value = true
        if (!isProcessing) {
            startSpeechSession()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        MaxBus.listening.value = false
        MaxBus.level.value = 0f
        MaxBus.status.value = "Max बंद है"
        MaxBubble.hide(this)
        handler.removeCallbacksAndMessages(null)
        destroyRecognizer()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun initAndStartListening() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            MaxBus.status.value = "Speech recognition उपलब्ध नहीं है"
            return
        }
        destroyRecognizer()
        recognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    isListeningActive = true
                    if (!isProcessing) {
                        MaxBus.status.value = if (wakeWordOnlyMode) "सुन रहा हूँ ('hello Max')..." else "बोलिए..."
                    }
                }

                override fun onBeginningOfSpeech() {
                    if (!isProcessing) {
                        MaxBus.status.value = "आवाज़ सुन रहा हूँ..."
                    }
                }

                override fun onRmsChanged(rmsdB: Float) {
                    val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                    MaxBus.level.value = normalized
                }

                override fun onBufferReceived(buffer: ByteArray?) {}

                override fun onEndOfSpeech() {
                    MaxBus.level.value = 0f
                }

                override fun onError(error: Int) {
                    isListeningActive = false
                    MaxBus.level.value = 0f
                    if (!MaxBus.listening.value || isProcessing) return
                    handler.postDelayed({
                        if (MaxBus.listening.value && !isProcessing) {
                            startSpeechSession()
                        }
                    }, 350)
                }

                override fun onResults(results: Bundle?) {
                    isListeningActive = false
                    MaxBus.level.value = 0f
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val spokenText = matches?.firstOrNull()?.trim().orEmpty()
                    if (spokenText.isNotEmpty()) {
                        handleSpokenText(spokenText)
                    } else if (MaxBus.listening.value && !isProcessing) {
                        startSpeechSession()
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val partial = matches?.firstOrNull()?.trim().orEmpty()
                    if (partial.isNotEmpty() && !isProcessing) {
                        val normalized = normalizeHindiText(partial)
                        if (wakeWordOnlyMode && normalized.contains("hello max")) {
                            wakeWordOnlyMode = false
                            MaxBus.status.value = "जी Boss, बोलिए..."
                        }
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
        }
        startSpeechSession()
    }

    private fun startSpeechSession() {
        val sr = recognizer ?: run {
            initAndStartListening()
            return
        }
        if (isListeningActive || isProcessing) return

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        }
        try {
            sr.startListening(intent)
        } catch (_: Exception) {
            handler.postDelayed({
                if (MaxBus.listening.value && !isProcessing) {
                    initAndStartListening()
                }
            }, 500)
        }
    }

    private fun handleSpokenText(rawText: String) {
        val clean = normalizeHindiText(rawText)
        if (clean.contains("hello max")) {
            val idx = clean.indexOf("hello max")
            val afterWake = rawText.substring(minOf(rawText.length, idx + "hello max".length)).trim()
            wakeWordOnlyMode = false
            if (afterWake.isNotEmpty()) {
                processCommand(afterWake)
            } else {
                MaxBus.status.value = "जी Boss, क्या काम है?"
                startSpeechSession()
            }
            return
        }

        if (!wakeWordOnlyMode) {
            processCommand(rawText)
        } else {
            startSpeechSession()
        }
    }

    private fun processCommand(command: String) {
        isProcessing = true
        MaxBus.status.value = "सोच रहा हूँ..."
        serviceScope.launch {
            try {
                val reply = MaxBrain.ask(this@MaxService, command)
                MaxBus.status.value = reply
                MaxActions.speak(this@MaxService, reply) {
                    isProcessing = false
                    wakeWordOnlyMode = true
                    if (MaxBus.listening.value) {
                        MaxBus.status.value = "'hello Max' बोलें या mic दबाएं"
                        startSpeechSession()
                    }
                }
            } catch (_: Exception) {
                isProcessing = false
                wakeWordOnlyMode = true
                MaxBus.status.value = "जवाब लाने में दिक्कत आई"
                if (MaxBus.listening.value) {
                    startSpeechSession()
                }
            }
        }
    }

    private fun normalizeHindiText(input: String): String {
        return input.lowercase()
            .replace("हैलो मैक्स", "hello max")
            .replace("हेलो मैक्स", "hello max")
            .replace("हैलो max", "hello max")
            .replace("हेलो max", "hello max")
            .replace("हैलो", "hello")
            .replace("हेलो", "hello")
            .replace("मैक्स", "max")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun destroyRecognizer() {
        try {
            recognizer?.cancel()
            recognizer?.destroy()
        } catch (_: Exception) {
        }
        recognizer = null
        isListeningActive = false
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Max Assistant Service",
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(text: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingOpen = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, MaxService::class.java).apply {
            action = ACTION_STOP
        }
        val pendingStop = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Max")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentIntent(pendingOpen)
            .addAction(android.R.drawable.ic_delete, "बंद करें", pendingStop)
            .setOngoing(true)
            .build()
    }
}
