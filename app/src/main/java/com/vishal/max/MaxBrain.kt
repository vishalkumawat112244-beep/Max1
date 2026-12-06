package com.vishal.max

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object MaxBrain {

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()

    suspend fun ask(context: Context, userMessage: String): String = withContext(Dispatchers.IO) {
        val cleanInput = userMessage.trim()
        if (cleanInput.isEmpty()) {
            return@withContext "जी Boss, बताइए क्या पूछना है?"
        }

        val apiKey = MaxPrefs.get(context, MaxPrefs.GEMINI_KEY, "").trim()
        val model = MaxPrefs.get(context, MaxPrefs.GEMINI_MODEL, MaxPrefs.DEFAULT_GEMINI_MODEL)
            .trim()
            .ifEmpty { MaxPrefs.DEFAULT_GEMINI_MODEL }

        if (apiKey.isEmpty()) {
            return@withContext "Gemini API key सेट नहीं है। Settings में जाकर Gemini API key डालें।"
        }

        val userName = MaxPrefs.get(context, MaxPrefs.USER_NAME, "Boss").trim().ifEmpty { "Boss" }
        val memory = MaxPrefs.get(context, MaxPrefs.MEMORY, "").trim()

        val systemInstruction = buildString {
            append("आप 'Max' नाम के एक तेज़, मददगार और भरोसेमंद Android AI असिस्टेंट हैं। ")
            append("यूज़र का नाम '$userName' है — सम्मान और अपनापन रखते हुए बात करें। ")
            append("जवाब छोटा, सीधा और बोलने में आसान रखें (आमतौर पर 1 से 3 वाक्य), जब तक विस्तार से न पूछा जाए। ")
            append("ज़रूरत पड़े तो Hinglish या सरल हिंदी में जवाब दें। ")
            if (memory.isNotEmpty()) {
                append("याद रखने योग्य जानकारी: $memory")
            }
        }

        val payload = JSONObject().apply {
            put("system_instruction", JSONObject().apply {
                put("parts", JSONArray().apply {
                    put(JSONObject().put("text", systemInstruction))
                })
            })
            put("contents", JSONArray().apply {
                put(JSONObject().apply {
                    put("role", "user")
                    put("parts", JSONArray().apply {
                        put(JSONObject().put("text", cleanInput))
                    })
                })
            })
        }

        val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey"
        val body = payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        val request = Request.Builder()
            .url(url)
            .post(body)
            .build()

        try {
            client.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext "Gemini API एरर (${response.code})। Settings में API key और model जांचें।"
                }
                val root = JSONObject(rawBody)
                val candidates = root.optJSONArray("candidates")
                val firstPart = candidates
                    ?.optJSONObject(0)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts")
                    ?.optJSONObject(0)
                val replyText = firstPart?.optString("text")?.trim().orEmpty()
                if (replyText.isNotEmpty()) replyText else "मुझे कोई जवाब नहीं मिला।"
            }
        } catch (_: Exception) {
            "इंटरनेट या Gemini कनेक्शन में दिक्कत आई।"
        }
    }
}
