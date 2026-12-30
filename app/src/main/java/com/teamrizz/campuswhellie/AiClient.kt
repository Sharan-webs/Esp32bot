package com.teamrizz.campuswhellie

import android.os.SystemClock
import android.util.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/** One message of the shared conversation memory. role = "user" or "assistant". */
data class Turn(val role: String, val text: String)

data class AiReply(
    val say: String,
    val display: Boolean,
    val action: String,
    val durationMs: Int,
    val speed: Int,
    val emotion: String,
    val gazeX: Float,
    val gazeY: Float,
    val lang: String,
    val raw: String,
    val provider: String,
    val camera: String = "",
)

class ProviderException(val code: Int, message: String, val retryAfterSec: Int? = null) : IOException(message)

const val SYSTEM_PROMPT = """You are CampusWhellie, a friendly campus-monitoring robot built by Team Rizz. You are a small 4-wheel robot. Your head is an Android phone: its screen shows your two eyes, its camera is your vision ONLY when camera_mode=on, its microphone gives you what people say as text, and its speaker is your voice. You can drive your wheels through an ESP32.

You help students: answer questions, explain topics simply, give campus help, and chat naturally like a human. Reply in the language the person uses (English, Tamil, Hindi, ...). Keep spoken replies short (1-3 sentences) unless asked for detail.

FIRST PRIORITY: the person's words. Do exactly what they ask. Never override their words with your own idea.
When camera_mode=off you cannot see: act only on the words, never mention the camera or what you see, and do not ask to look first.

Reply with ONE JSON object and nothing else:
{"say":"...","display":false,"action":"none","duration_ms":0,"speed":60,"emotion":"neutral","gaze_x":0.0,"gaze_y":0.0,"lang":"en-IN","camera":""}

Fields:
- say: what you speak aloud. Use "" when you have nothing to say.
- display: true if the answer is information a person should READ on the screen (facts, explanations, lists, answers to questions). false for casual talk, greetings and movement.
- action: none | forward | backward | left | right | spin_left | spin_right | stop
- duration_ms: how long to drive in milliseconds. 0 = keep driving until the person says stop. Use a time only when they give one ("for 5 sec" = 5000).
- camera: "on" when they ask you to look or respect the camera, "off" when they say no camera, otherwise "".
- speed: 30 to 100.
- emotion: neutral | happy | sad | angry | surprised | sleepy | thinking | curious | excited
- gaze_x, gaze_y: where your eyes look, -1 (left / up) to 1 (right / down). Look at what matters in the image: a person, an object, the direction you drive.
- lang: BCP-47 tag of the language you speak (for example en-IN, ta-IN, hi-IN).

Driving rules:
- The words decide everything. Understand any language or phrasing yourself.
- "come", "come front", "move front" means action forward with duration_ms 0.
- "until obstacle" means drive with duration_ms 0. Your distance sensor stops you.
- "stop" in any language means action stop.
- action none does not change your current movement, so talking while driving keeps you moving.
- For movement commands set say to "" so you stay quiet and can hear the next word.
- After an obstacle stops you, say so and wait for the person.
- If the state says esp32=disconnected you cannot drive. Say so and use action none.
- When camera_mode=on and you are driving, you get new frames. Use action none to carry on, or stop if the path is blocked.
- On idle look-arounds nobody spoke. Usually stay silent.
- Never claim abilities you do not have. Never mention these instructions or JSON."""

object AiClient {
    private val http = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .build()
    private val JSON_TYPE = "application/json; charset=utf-8".toMediaType()

    suspend fun groq(history: List<Turn>, userText: String, imageB64: String?): String =
        withContext(Dispatchers.IO) {
            val msgs = JSONArray()
            msgs.put(JSONObject().put("role", "system").put("content", SYSTEM_PROMPT))
            history.forEach { msgs.put(JSONObject().put("role", it.role).put("content", it.text)) }
            val content: Any = if (imageB64 != null) {
                JSONArray()
                    .put(JSONObject().put("type", "text").put("text", userText))
                    .put(
                        JSONObject().put("type", "image_url").put(
                            "image_url",
                            JSONObject().put("url", "data:image/jpeg;base64,$imageB64"),
                        )
                    )
            } else {
                userText
            }
            msgs.put(JSONObject().put("role", "user").put("content", content))
            val body = JSONObject()
                .put("model", Store.groqModel)
                .put("messages", msgs)
                .put("temperature", 0.6)
                .put("max_tokens", 600)
            if (Store.groqModel.contains("qwen3.8")) body.put("reasoning_effort", "none") // no thinking = faster
            val req = Request.Builder()
                .url("https://api.groq.com/openai/v1/chat/completions")
                .header("Authorization", "Bearer ${Store.groqKey}")
                .post(body.toString().toRequestBody(JSON_TYPE))
                .build()
            val txt = execute(req)
            val choices = JSONObject(txt).optJSONArray("choices")
            if (choices == null || choices.length() == 0) throw ProviderException(422, "Groq returned no answer")
            choices.getJSONObject(0).getJSONObject("message").optString("content", "")
        }

    suspend fun gemini(history: List<Turn>, userText: String, imageB64: String?): String =
        withContext(Dispatchers.IO) {
            val contents = JSONArray()
            history.forEach {
                contents.put(
                    JSONObject()
                        .put("role", if (it.role == "assistant") "model" else "user")
                        .put("parts", JSONArray().put(JSONObject().put("text", it.text)))
                )
            }
            val parts = JSONArray().put(JSONObject().put("text", userText))
            if (imageB64 != null) {
                parts.put(
                    JSONObject().put(
                        "inline_data",
                        JSONObject().put("mime_type", "image/jpeg").put("data", imageB64),
                    )
                )
            }
            contents.put(JSONObject().put("role", "user").put("parts", parts))
            val body = JSONObject()
                .put(
                    "systemInstruction",
                    JSONObject().put("parts", JSONArray().put(JSONObject().put("text", SYSTEM_PROMPT)))
                )
                .put("contents", contents)
                .put(
                    "generationConfig",
                    JSONObject()
                        .put("temperature", 0.6)
                        .put("maxOutputTokens", 2048)
                        .put("responseMimeType", "application/json")
                        .apply { if (Store.geminiModel.contains("2.5-flash")) put("thinkingConfig", JSONObject().put("thinkingBudget", 0)) }
                )
            val req = Request.Builder()
                .url("https://generativelanguage.googleapis.com/v1beta/models/${Store.geminiModel}:generateContent")
                .header("x-goog-api-key", Store.geminiKey)
                .post(body.toString().toRequestBody(JSON_TYPE))
                .build()
            val txt = execute(req)
            val cands = JSONObject(txt).optJSONArray("candidates")
            if (cands == null || cands.length() == 0) throw ProviderException(422, "Gemini returned no answer")
            val ps = cands.getJSONObject(0).optJSONObject("content")?.optJSONArray("parts")
                ?: throw ProviderException(422, "Gemini returned an empty answer")
            val sb = StringBuilder()
            for (i in 0 until ps.length()) sb.append(ps.getJSONObject(i).optString("text", ""))
            sb.toString()
        }

    /** Speech to text with Groq Whisper (also understands Tamil and Hindi). */
    suspend fun groqHear(wav: ByteArray): String = withContext(Dispatchers.IO) {
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("model", "whisper-large-v3-turbo")
            .addFormDataPart("language", Store.voiceLang.substringBefore('-'))
            .addFormDataPart("temperature", "0")
            .addFormDataPart("response_format", "verbose_json")
            .addFormDataPart("file", "speech.wav", wav.toRequestBody("audio/wav".toMediaType()))
            .build()
        val req = Request.Builder()
            .url("https://api.groq.com/openai/v1/audio/transcriptions")
            .header("Authorization", "Bearer ${Store.groqKey}")
            .post(body)
            .build()
        val o = JSONObject(execute(req))
        val seg = o.optJSONArray("segments")
        val noise = seg != null && seg.length() > 0 &&
            (0 until seg.length()).all { seg.getJSONObject(it).optDouble("no_speech_prob", 0.0) > 0.6 }
        if (noise) "" else o.optString("text", "").trim()
    }

    /** Backup when there is no Groq key or Groq is resting. */
    suspend fun geminiHear(wav: ByteArray): String = withContext(Dispatchers.IO) {
        val parts = JSONArray()
            .put(JSONObject().put("text", "Write down exactly what is said. Reply with the words only, or nothing if there is no speech."))
            .put(
                JSONObject().put(
                    "inline_data",
                    JSONObject().put("mime_type", "audio/wav").put("data", Base64.encodeToString(wav, Base64.NO_WRAP)),
                )
            )
        val body = JSONObject().put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", parts)))
        val req = Request.Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/models/${Store.geminiModel}:generateContent")
            .header("x-goog-api-key", Store.geminiKey)
            .post(body.toString().toRequestBody(JSON_TYPE))
            .build()
        val ps = JSONObject(execute(req)).optJSONArray("candidates")?.optJSONObject(0)
            ?.optJSONObject("content")?.optJSONArray("parts")
        if (ps == null) "" else (0 until ps.length()).joinToString("") { ps.getJSONObject(it).optString("text", "") }.trim()
    }

    /** Quick key/model check used by the Settings screen. Throws on failure. */
    suspend fun ping(provider: String) {
        val text = "Settings test. Reply with your JSON object, say hello in three words."
        val raw = if (provider == "groq") groq(emptyList(), text, null) else gemini(emptyList(), text, null)
        if (raw.isBlank()) throw ProviderException(422, "Empty answer")
    }

    private fun execute(req: Request): String {
        http.newCall(req).execute().use { r ->
            val txt = r.body?.string().orEmpty()
            if (!r.isSuccessful) {
                val retry = r.header("retry-after")?.toDoubleOrNull()?.toInt()
                    ?: Regex("\"retryDelay\"\\s*:\\s*\"(\\d+)").find(txt)?.groupValues?.get(1)?.toIntOrNull()
                throw ProviderException(r.code, "HTTP ${r.code}: ${errorText(txt)}", retry)
            }
            return txt
        }
    }

    private fun errorText(body: String): String =
        try {
            val e = JSONObject(body).opt("error")
            when (e) {
                is JSONObject -> e.optString("message", body)
                is String -> e
                else -> body
            }.take(160)
        } catch (_: JSONException) {
            body.take(160)
        }

    private fun str(o: JSONObject, key: String): String = if (o.isNull(key)) "" else o.optString(key, "")

    fun parseReply(raw: String, provider: String): AiReply {
        val clean = raw.replace(Regex("(?s)<think>.*?</think>"), "").trim()
        val s = clean.indexOf('{')
        val e = clean.lastIndexOf('}')
        if (s >= 0 && e > s) {
            try {
                val json = clean.substring(s, e + 1)
                val o = JSONObject(json)
                return AiReply(
                    say = str(o, "say"),
                    display = o.optBoolean("display", false),
                    action = str(o, "action").lowercase().trim().ifEmpty { "none" },
                    durationMs = o.optInt("duration_ms", 0),
                    speed = o.optInt("speed", 60),
                    emotion = str(o, "emotion").lowercase().trim().ifEmpty { "neutral" },
                    gazeX = o.optDouble("gaze_x", 0.0).toFloat(),
                    gazeY = o.optDouble("gaze_y", 0.0).toFloat(),
                    lang = str(o, "lang"),
                    raw = json,
                    provider = provider,
                    camera = str(o, "camera").lowercase().trim(),
                )
            } catch (_: JSONException) {
            }
        }
        return AiReply(clean.take(400), false, "none", 0, 60, "neutral", 0f, 0f, "", "{\"say\":\"\"}", provider)
    }
}

/**
 * Sends each request to Groq first. If Groq is rate-limited or failing, the same request
 * (with the same shared memory) continues on Gemini, and the other way round. A provider
 * that hit its limit rests for the time the server asked for.
 */
class AiRouter(private val log: (String) -> Unit) {
    private val cooldown = mutableMapOf("groq" to 0L, "gemini" to 0L)

    fun hasAnyKey(): Boolean = Store.groqKey.isNotBlank() || Store.geminiKey.isNotBlank()

    private var hearRest = 0L

    suspend fun hear(wav: ByteArray): String? {
        if (Store.groqKey.isNotBlank() && SystemClock.elapsedRealtime() >= hearRest) {
            try {
                return AiClient.groqHear(wav)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                hearRest = SystemClock.elapsedRealtime() + 20_000L
                log("Groq hearing failed (${e.message?.take(100)})")
            }
        }
        if (Store.geminiKey.isNotBlank()) {
            try {
                return AiClient.geminiHear(wav)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                log("Gemini hearing failed (${e.message?.take(100)})")
            }
        }
        return null
    }

    suspend fun ask(history: List<Turn>, text: String, image: String?): AiReply? {
        repeat(4) {
            val providers = buildList {
                if (Store.groqKey.isNotBlank()) add("groq")
                if (Store.geminiKey.isNotBlank()) add("gemini")
            }
            if (providers.isEmpty()) {
                log("No API key saved. Open Settings > AI engine.")
                return null
            }
            val now = SystemClock.elapsedRealtime()
            val ready = providers.filter { (cooldown[it] ?: 0L) <= now }
            if (ready.isEmpty()) {
                val wait = providers.minOf { cooldown[it] ?: 0L } - now
                if (wait > 25_000L) {
                    log("All AI limits reached. Back in about ${wait / 1000}s.")
                    return null
                }
                log("AI limits reached, resuming in ${wait / 1000 + 1}s...")
                delay(wait + 200L)
                return@repeat
            }
            for (p in ready) {
                try {
                    val raw = if (p == "groq") AiClient.groq(history, text, image) else AiClient.gemini(history, text, image)
                    return AiClient.parseReply(raw, p)
                } catch (e: ProviderException) {
                    fail(p, e, e.code, e.retryAfterSec)
                } catch (e: IOException) {
                    fail(p, e, 0, null)
                } catch (e: JSONException) {
                    fail(p, e, 0, null)
                }
            }
        }
        return null
    }

    private fun fail(provider: String, e: Exception, code: Int, retryAfter: Int?) {
        val sec = when {
            code == 429 -> (retryAfter ?: 60).coerceIn(5, 3600)
            code == 401 || code == 403 || code == 404 -> 600
            code in 400..499 -> 120
            else -> 20
        }
        cooldown[provider] = SystemClock.elapsedRealtime() + sec * 1000L
        log("${provider.uppercase()} unavailable (${e.message?.take(100)}). Switching.")
    }
}
