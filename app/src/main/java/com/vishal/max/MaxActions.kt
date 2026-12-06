package com.vishal.max

import android.content.Context
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.concurrent.TimeUnit

object MaxActions {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(40, TimeUnit.SECONDS)
        .build()

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var mediaPlayer: MediaPlayer? = null

    fun ensureTts(context: Context, onReady: (() -> Unit)? = null) {
        if (tts != null && ttsReady) {
            onReady?.invoke()
            return
        }
        if (tts == null) {
            tts = TextToSpeech(context.applicationContext) { status ->
                ttsReady = (status == TextToSpeech.SUCCESS)
                if (ttsReady) {
                    val hindi = Locale("hi", "IN")
                    val res = tts?.setLanguage(hindi)
                    if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                        tts?.language = Locale.getDefault()
                    }
                    onReady?.invoke()
                }
            }
        } else {
            onReady?.invoke()
        }
    }

    fun speak(context: Context, text: String, onDone: () -> Unit = {}) {
        val cleanText = text.trim()
        if (cleanText.isEmpty()) {
            onDone()
            return
        }

        stopCurrentAudio()

        val cartesiaKey = MaxPrefs.get(context, MaxPrefs.CARTESIA_KEY, "").trim()
        val voiceId = MaxPrefs.get(context, MaxPrefs.CARTESIA_VOICE, "").trim()
        val modelId = MaxPrefs.get(context, MaxPrefs.CARTESIA_MODEL, MaxPrefs.DEFAULT_CARTESIA_MODEL)
            .trim()
            .ifEmpty { MaxPrefs.DEFAULT_CARTESIA_MODEL }
        val apiVersion = MaxPrefs.get(context, MaxPrefs.CARTESIA_VERSION, MaxPrefs.DEFAULT_CARTESIA_VERSION)
            .trim()
            .ifEmpty { MaxPrefs.DEFAULT_CARTESIA_VERSION }

        if (cartesiaKey.isNotEmpty() && voiceId.isNotEmpty()) {
            scope.launch {
                val audioBytes = fetchCartesiaAudio(cartesiaKey, voiceId, modelId, apiVersion, cleanText)
                if (audioBytes != null && audioBytes.isNotEmpty()) {
                    playAudioBytes(context, audioBytes, onDone)
                } else {
                    speakWithAndroidTts(context, cleanText, onDone)
                }
            }
        } else {
            speakWithAndroidTts(context, cleanText, onDone)
        }
    }

    private suspend fun fetchCartesiaAudio(
        apiKey: String,
        voiceId: String,
        modelId: String,
        apiVersion: String,
        text: String
    ): ByteArray? = withContext(Dispatchers.IO) {
        try {
            val payload = JSONObject().apply {
                put("model_id", modelId)
                put("transcript", text)
                put("voice", JSONObject().apply {
                    put("mode", "id")
                    put("id", voiceId)
                })
                put("output_format", JSONObject().apply {
                    put("container", "mp3")
                    put("sample_rate", 44100)
                    put("bit_rate", 128000)
                })
            }

            val body = payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
            val request = Request.Builder()
                .url("https://api.cartesia.ai/tts/bytes")
                .addHeader("Authorization", "Bearer $apiKey")
                .addHeader("Cartesia-Version", apiVersion)
                .addHeader("Content-Type", "application/json")
                .post(body)
                .build()

            httpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                resp.body?.bytes()
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun playAudioBytes(context: Context, bytes: ByteArray, onDone: () -> Unit) {
        try {
            val tempFile = File.createTempFile("max_speech_", ".mp3", context.cacheDir)
            FileOutputStream(tempFile).use { it.write(bytes) }

            val mp = MediaPlayer().apply {
                setDataSource(tempFile.absolutePath)
                setOnCompletionListener {
                    releasePlayer(tempFile)
                    mainHandler.post { onDone() }
                }
                setOnErrorListener { _, _, _ ->
                    releasePlayer(tempFile)
                    speakWithAndroidTts(context, "जवाब तैयार है।", onDone)
                    true
                }
                prepare()
                start()
            }
            mediaPlayer = mp
        } catch (_: Exception) {
            speakWithAndroidTts(context, "जवाब तैयार है।", onDone)
        }
    }

    private fun speakWithAndroidTts(context: Context, text: String, onDone: () -> Unit) {
        ensureTts(context) {
            val engine = tts
            if (engine == null || !ttsReady) {
                mainHandler.postDelayed({ onDone() }, 600)
                return@ensureTts
            }
            val utteranceId = "max_utt_${System.currentTimeMillis()}"
            engine.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
                override fun onStart(id: String?) {}
                override fun onDone(id: String?) {
                    if (id == utteranceId) {
                        mainHandler.post { onDone() }
                    }
                }

                @Deprecated("Deprecated in Java")
                override fun onError(id: String?) {
                    mainHandler.post { onDone() }
                }
            })
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        }
    }

    private fun stopCurrentAudio() {
        try {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        } catch (_: Exception) {
        }
        mediaPlayer = null
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
    }

    private fun releasePlayer(tempFile: File?) {
        try {
            mediaPlayer?.release()
        } catch (_: Exception) {
        }
        mediaPlayer = null
        try {
            tempFile?.delete()
        } catch (_: Exception) {
        }
    }
}
