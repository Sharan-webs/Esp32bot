package com.teamrizz.campuswhellie

import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/** One message of the conversation. role = "system", "user" or "assistant". */
data class Turn(val role: String, val text: String)

/** A free AI service. Every one speaks the same "chat completions" language. */
enum class Provider(
    val title: String,
    val url: String,
    val defaultModels: String,
    val keyHint: String,
) {
    GROQ(
        "Groq", "https://api.groq.com/openai/v1",
        "openai/gpt-oss-20b, qwen/qwen3.8-27b, openai/gpt-oss-120b", "console.groq.com",
    ),
    GEMINI(
        "Gemini", "https://generativelanguage.googleapis.com/v1beta/openai",
        "gemini-3.5-flash-lite, gemini-3.1-flash-lite, gemini-3.8-flash", "aistudio.google.com",
    ),
    CEREBRAS("Cerebras", "https://api.cerebras.ai/v1", "gpt-oss-120b", "cloud.cerebras.ai"),
    OPENROUTER("OpenRouter", "https://openrouter.ai/api/v1", "openrouter/free", "openrouter.ai"),
    LOCAL("My own LLM", "http://127.0.0.1:8080/v1", "", "llama.cpp / Ollama in Termux");

    fun sees(model: String): Boolean =
        this == GEMINI || this == OPENROUTER || model.contains("qwen3.8") || model.contains("vision")
}

data class Route(val provider: Provider, val model: String) {
    val id get() = "${provider.name}|$model"
    val label get() = "${provider.title} $model"
}

class HttpFail(val code: Int, message: String, val retryAfterSec: Int?) : IOException(message)

/**
 * Picks the quickest healthy free model. If it has not started answering within [HEDGE_MS],
 * a second one is asked too and whichever speaks first wins. A model that hits its limit rests.
 */
class AiRouter(private val log: (String) -> Unit) {
    private val restUntil = HashMap<String, Long>()
    private val speedMs = HashMap<String, Long>()

    var lastRoute = ""
        private set
    var lastFirstWordMs = 0L
        private set

    private fun now() = SystemClock.elapsedRealtime()

    fun routes(): List<Route> = Provider.values().flatMap { p ->
        val usable = if (p == Provider.LOCAL) Store.models(p).isNotBlank() else Store.key(p).isNotBlank()
        if (!usable) emptyList()
        else Store.models(p).split(',').map { it.trim() }.filter { it.isNotEmpty() }.map { Route(p, it) }
    }

    private fun candidates(needsEyes: Boolean): List<Route> {
        val t = now()
        return routes()
            .filter { (!needsEyes || it.provider.sees(it.model)) && (restUntil[it.id] ?: 0L) <= t }
            .mapIndexed { i, r -> r to (speedMs[r.id] ?: (700L + i * 60L)) }
            .sortedBy { it.second }
            .map { it.first }
    }

    private sealed interface Msg {
        class Delta(val id: Int, val text: String) : Msg
        class Done(val id: Int) : Msg
        class Fail(val id: Int, val error: Exception) : Msg
    }

    /** Streams one answer. Returns false when no model could answer. */
    suspend fun ask(turns: List<Turn>, imageB64: String?, onDelta: (String) -> Unit): Boolean = coroutineScope {
        val queue = candidates(imageB64 != null)
        if (queue.isEmpty()) return@coroutineScope false
        val inbox = Channel<Msg>(Channel.UNLIMITED)
        val calls = HashMap<Int, Call>()
        val started = HashMap<Int, Long>()
        var next = 0
        var running = 0
        var winner = -1

        fun launchNext() {
            val id = next++
            val call = chatCall(queue[id], turns, imageB64)
            calls[id] = call
            started[id] = now()
            running++
            launch(Dispatchers.IO) {
                try {
                    read(call) { inbox.trySend(Msg.Delta(id, it)) }
                    inbox.trySend(Msg.Done(id))
                } catch (e: Exception) {
                    inbox.trySend(Msg.Fail(id, e))
                }
            }
        }

        try {
            launchNext()
            var answered = false
            while (true) {
                val mayHedge = winner < 0 && running < 2 && next < queue.size
                val msg = withTimeoutOrNull(if (mayHedge) HEDGE_MS else 20_000L) { inbox.receive() }
                if (msg == null) {
                    if (!mayHedge) break
                    launchNext()
                    continue
                }
                when (msg) {
                    is Msg.Delta -> {
                        if (winner < 0) {
                            winner = msg.id
                            val route = queue[winner]
                            val ms = now() - (started[winner] ?: now())
                            speedMs[route.id] = speedMs[route.id]?.let { (it * 2 + ms) / 3 } ?: ms
                            lastRoute = route.label
                            lastFirstWordMs = ms
                            Store.countRequest()
                            calls.forEach { (id, c) -> if (id != winner) c.cancel() }
                        }
                        if (msg.id == winner) {
                            answered = true
                            onDelta(msg.text)
                        }
                    }
                    is Msg.Done -> {
                        running--
                        if (msg.id == winner) break
                        if (winner < 0) {
                            if (next < queue.size) launchNext() else if (running == 0) break
                        }
                    }
                    is Msg.Fail -> {
                        running--
                        if (msg.id == winner) break
                        if (winner < 0) {
                            rest(queue[msg.id], msg.error)
                            if (next < queue.size) launchNext() else if (running == 0) break
                        }
                    }
                }
            }
            answered
        } finally {
            calls.values.forEach { it.cancel() }
        }
    }

    private fun rest(r: Route, e: Exception) {
        val http = e as? HttpFail
        val sec = when (http?.code) {
            429 -> (http.retryAfterSec ?: 60).coerceIn(5, 3600)
            401, 403, 404 -> 600
            null -> 15
            else -> 60
        }
        restUntil[r.id] = now() + sec * 1000L
        if (http?.code == 401 || http?.code == 403) {
            routes().filter { it.provider == r.provider }.forEach { restUntil[it.id] = now() + sec * 1000L }
        }
        log("${r.label}: ${e.message?.take(110)}  (resting ${sec}s)")
    }

    private fun chatCall(r: Route, turns: List<Turn>, imageB64: String?): Call {
        val msgs = JSONArray()
        turns.forEachIndexed { i, t ->
            val content: Any = if (i == turns.lastIndex && imageB64 != null) {
                JSONArray()
                    .put(JSONObject().put("type", "text").put("text", t.text))
                    .put(
                        JSONObject().put("type", "image_url")
                            .put("image_url", JSONObject().put("url", "data:image/jpeg;base64,$imageB64"))
                    )
            } else t.text
            msgs.put(JSONObject().put("role", t.role).put("content", content))
        }
        val body = JSONObject()
            .put("model", r.model)
            .put("messages", msgs)
            .put("stream", true)
            .put("temperature", 0.8)
            .put("max_tokens", 700)
        // the least thinking each model allows = the quickest first word
        when {
            r.provider == Provider.GROQ && "gpt-oss" in r.model -> {
                body.put("reasoning_effort", "low")
                body.put("include_reasoning", false)
            }
            r.provider == Provider.GROQ && "qwen3.8" in r.model -> body.put("reasoning_effort", "none")
            r.provider == Provider.GEMINI && "flash-lite" in r.model -> body.put("reasoning_effort", "minimal")
            r.provider == Provider.GEMINI -> body.put("reasoning_effort", "low")
        }
        val base = if (r.provider == Provider.LOCAL) Store.localUrl else r.provider.url
        val req = Request.Builder()
            .url(base.trimEnd('/') + "/chat/completions")
            .apply { if (Store.key(r.provider).isNotBlank()) header("Authorization", "Bearer ${Store.key(r.provider)}") }
            .post(body.toString().toRequestBody(JSON_TYPE))
            .build()
        return http.newCall(req)
    }

    private fun read(call: Call, onText: (String) -> Unit) {
        call.execute().use { res ->
            if (!res.isSuccessful) throw failure(res.code, res.header("retry-after"), res.body?.string().orEmpty())
            val src = res.body?.source() ?: throw IOException("Empty answer")
            var got = false
            while (true) {
                val line = src.readUtf8Line() ?: break
                if (!line.startsWith("data:")) continue
                val data = line.substring(5).trim()
                if (data == "[DONE]") break
                val delta = runCatching {
                    JSONObject(data).getJSONArray("choices").getJSONObject(0).getJSONObject("delta")
                }.getOrNull() ?: continue
                if (delta.isNull("content")) continue
                val piece = delta.optString("content")
                if (piece.isNotEmpty()) {
                    got = true
                    onText(piece)
                }
            }
            if (!got) throw IOException("No words in answer")
        }
    }

    /** Settings "Test" button: asks every model of one provider and reports each. */
    suspend fun test(p: Provider): String = withContext(Dispatchers.IO) {
        val models = Store.models(p).split(',').map { it.trim() }.filter { it.isNotEmpty() }
        if (models.isEmpty()) return@withContext "Type a model name first"
        models.joinToString("\n") { m ->
            try {
                val t0 = now()
                read(chatCall(Route(p, m), listOf(Turn("user", "Say hi in three words.")), null)) {}
                "OK  $m  (${now() - t0} ms)"
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                "FAIL  $m: ${e.message?.take(100)}"
            }
        }
    }

    private var whisperRest = 0L

    /** Optional sharper second listen with Groq Whisper. Null means use the offline words. */
    suspend fun whisper(wav: ByteArray): String? = withContext(Dispatchers.IO) {
        if (Store.key(Provider.GROQ).isBlank() || now() < whisperRest) return@withContext null
        try {
            val body = MultipartBody.Builder().setType(MultipartBody.FORM)
                .addFormDataPart("model", "whisper-large-v3-turbo")
                .addFormDataPart("language", Store.voiceLang.substringBefore('-'))
                .addFormDataPart("file", "speech.wav", wav.toRequestBody("audio/wav".toMediaType()))
                .build()
            val req = Request.Builder()
                .url(Provider.GROQ.url + "/audio/transcriptions")
                .header("Authorization", "Bearer ${Store.key(Provider.GROQ)}")
                .post(body)
                .build()
            val quick = http.newBuilder().callTimeout(4, TimeUnit.SECONDS).build()
            quick.newCall(req).execute().use { r ->
                val txt = r.body?.string().orEmpty()
                if (!r.isSuccessful) throw failure(r.code, r.header("retry-after"), txt)
                JSONObject(txt).optString("text").trim()
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            val limit = (e as? HttpFail)?.takeIf { it.code == 429 }
            whisperRest = now() + (limit?.retryAfterSec ?: if (limit != null) 600 else 20) * 1000L
            log("Whisper: ${e.message?.take(100)}")
            null
        }
    }

    private fun failure(code: Int, retry: String?, body: String): HttpFail {
        val message = runCatching { JSONObject(body).getJSONObject("error").getString("message") }.getOrDefault(body)
        return HttpFail(code, "HTTP $code: ${message.take(160)}", retry?.toDoubleOrNull()?.toInt())
    }

    private companion object {
        const val HEDGE_MS = 1600L
        val JSON_TYPE = "application/json; charset=utf-8".toMediaType()
        val http: OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()
    }
}
