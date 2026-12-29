package com.teamrizz.campuswhellie

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.Bundle
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Base64
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.max

const val K_SYS = 0
const val K_IN = 1
const val K_OUT = 2
const val K_ACT = 3
const val K_ERR = 4

class TermLine(val id: Long, val text: String, val kind: Int)

/**
 * The "Full AI" brain loop. Nothing here understands commands: every sentence, frame and
 * sensor event is handed to the AI, and the AI's JSON answer is executed as-is
 * (speech, eye emotion, gaze and wheel movement).
 */
class AiEngine(
    private val app: Context,
    val eyes: EyeState,
    private val terminalMode: Boolean,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    // ---- UI state -------------------------------------------------------
    val lines = mutableStateListOf<TermLine>()
    var displayText by mutableStateOf<String?>(null)
    var liveHeard by mutableStateOf("")

    private var nextId = 0L
    private fun log(text: String, kind: Int = K_SYS) {
        lines.add(TermLine(nextId++, text, kind))
        while (lines.size > 80) lines.removeAt(0)
    }

    // ---- AI -------------------------------------------------------------
    private val router = AiRouter { log(it, K_ERR) }
    private val history = ArrayList<Turn>()

    private sealed interface Ev {
        data class Heard(val text: String) : Ev
        data class Observe(val moving: Boolean) : Ev
        data class Obstacle(val cm: Int) : Ev
    }

    private val events = Channel<Ev>(Channel.UNLIMITED)
    private var pending = 0
    private var busy = false
    private var active = false
    private var lastObs = 0L

    // ---- camera ---------------------------------------------------------
    private val analysisExecutor = Executors.newSingleThreadExecutor()
    private var cameraProvider: ProcessCameraProvider? = null

    @Volatile private var wantFrame = false
    @Volatile private var frameB64: String? = null
    @Volatile private var frameSeq = 0L

    // ---- speech ---------------------------------------------------------
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var speaking = false
    private var speakDeadline = 0L
    private var recognizer: SpeechRecognizer? = null
    private var listenJob: Job? = null
    private var textJob: Job? = null

    // ---- driving --------------------------------------------------------
    private var currentMove = "stopped"
    private var moveJob: Job? = null

    fun start(owner: LifecycleOwner) {
        active = true
        log("CampusWhellie engine booting...")
        loadMemory()
        initTts()
        startCamera(owner)
        scope.launch {
            val ok = BtLink.ensureConnected(app)
            if (ok) log("ESP32 link: connected") else log("ESP32 link: not connected (Settings > Connect with ESP32)", K_ERR)
        }
        scope.launch {
            BtLink.lines.collect { l ->
                if (l.startsWith("OBS")) {
                    stopMove()
                    log("ESP32 sensor: obstacle ${l.substringAfter(',', "?")} cm", K_ACT)
                    enqueue(Ev.Obstacle(l.substringAfter(',', "0").toIntOrNull() ?: 0))
                }
            }
        }
        if (!router.hasAnyKey()) log("No API key saved. Open Settings > AI engine.", K_ERR)
        scope.launch { worker() }
        scope.launch { ticker() }
        scope.launch {
            delay(1200)
            startListening()
        }
    }

    fun stop() {
        active = false
        stopMove()
        listenJob?.cancel()
        textJob?.cancel()
        runCatching { recognizer?.destroy() }
        recognizer = null
        runCatching { tts?.stop() }
        runCatching { tts?.shutdown() }
        runCatching { cameraProvider?.unbindAll() }
        analysisExecutor.shutdown()
        events.close()
        scope.cancel()
    }

    // ================= event loop =========================================

    private fun enqueue(ev: Ev) {
        pending++
        events.trySend(ev)
    }

    private suspend fun worker() {
        for (ev in events) {
            busy = true
            try {
                handle(ev)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("ERR ${e.message}", K_ERR)
            }
            busy = false
            pending--
            lastObs = SystemClock.elapsedRealtime()
        }
    }

    private suspend fun ticker() {
        var lastBeat = 0L
        while (scope.isActive) {
            delay(800)
            val now = SystemClock.elapsedRealtime()
            if (speaking && now > speakDeadline) speakingDone()
            if (now - lastBeat > 15_000L) {
                lastBeat = now
                val mic = if (eyes.listening) "hearing" else "listening"
                val bt = if (BtLink.isConnected()) "connected" else "offline"
                log("SYS  cam ${if (cameraProvider != null) "on" else "off"} | mic $mic | esp32 $bt")
            }
            if (!router.hasAnyKey() || busy || speaking || pending > 0) continue
            val moving = currentMove != "stopped"
            val gap = if (moving) 2200L else 20_000L
            if (now - lastObs >= gap) {
                lastObs = now
                enqueue(Ev.Observe(moving))
            }
        }
    }

    private suspend fun handle(ev: Ev) {
        val state = "esp32=${if (BtLink.isConnected()) "connected" else "disconnected"}; moving=$currentMove" +
            (if (BtLink.distanceCm >= 0) "; distance_cm=${BtLink.distanceCm}" else "")
        val event = when (ev) {
            is Ev.Heard -> "A person said: \"${ev.text}\""
            is Ev.Observe ->
                if (ev.moving) "You are driving. Check the new camera frame for obstacles, then continue or stop."
                else "Idle look-around. Nobody spoke. Usually stay silent."
            is Ev.Obstacle -> "Your distance sensor stopped you: obstacle at ${ev.cm} cm. Tell the person and decide what to do."
        }
        if (ev !is Ev.Observe) eyes.setEmotion("thinking", 8000L)
        val frame = captureFrame()
        val prompt = "[STATE] $state\n[EVENT] $event\n" +
            if (frame == null) "(camera frame unavailable)" else "(camera frame attached)"
        val reply = router.ask(history.toList(), prompt, frame)
        if (reply == null) {
            if (ev is Ev.Heard) {
                val msg = "I need a moment to think. Please try again."
                log("AI  offline: $msg", K_ERR)
                speak(msg, "")
                eyes.setEmotion("sad", 4000L)
            }
            return
        }
        applyReply(reply, ev)
        val meaningful = ev !is Ev.Observe || reply.say.isNotBlank() || reply.action !in setOf("none", "")
        if (meaningful) memorize(Turn("user", prompt), Turn("assistant", reply.raw))
    }

    private fun applyReply(r: AiReply, ev: Ev) {
        eyes.setEmotion(r.emotion, if (ev is Ev.Observe && !ev.moving) 25_000L else 9000L)
        eyes.lookAt(r.gazeX, r.gazeY, 5000L)
        val act = if (r.action == "none" || r.action.isEmpty()) "" else "  >> ${r.action} ${r.speed}% ${r.durationMs}ms"
        log("AI(${r.provider})  \"${r.say}\"  [${r.emotion}]$act", K_OUT)
        if (r.say.isNotBlank()) {
            speak(r.say, r.lang)
            if (!terminalMode && r.display) showText(r.say)
        }
        when (r.action) {
            "forward", "backward", "left", "right", "spin_left", "spin_right" ->
                startMove(r.action, r.speed, r.durationMs)
            else -> {
                if (r.action == "stop" || (ev is Ev.Observe && ev.moving)) {
                    stopMove()
                    log("ACT  stop", K_ACT)
                }
            }
        }
    }

    // ================= memory =============================================

    private fun loadMemory() {
        history.clear()
        try {
            val arr = JSONArray(Store.memory)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                history.add(Turn(o.getString("r"), o.getString("t")))
            }
        } catch (_: Exception) {
            history.clear()
        }
        if (history.isNotEmpty()) log("Memory: ${history.size / 2} earlier exchanges loaded")
    }

    private fun memorize(vararg turns: Turn) {
        history.addAll(turns)
        while (history.size > 16) history.removeAt(0)
        while (history.isNotEmpty() && history[0].role != "user") history.removeAt(0)
        val arr = JSONArray()
        history.forEach { arr.put(JSONObject().put("r", it.role).put("t", it.text)) }
        Store.memory = arr.toString()
    }

    // ================= driving ============================================

    private fun mix(action: String, s: Int): Pair<Int, Int>? {
        val turn = (s * 0.7f).toInt()
        return when (action) {
            "forward" -> Pair(s, s)
            "backward" -> Pair(-s, -s)
            "left" -> Pair(-turn, turn)
            "right" -> Pair(turn, -turn)
            "spin_left" -> Pair(-s, s)
            "spin_right" -> Pair(s, -s)
            else -> null
        }
    }

    private fun startMove(action: String, speedIn: Int, durIn: Int) {
        if (!BtLink.isConnected()) {
            log("ACT  cannot drive: ESP32 not connected", K_ERR)
            return
        }
        val speed = speedIn.coerceIn(30, 100)
        val dur = durIn.coerceIn(300, 3000)
        val (l, r) = mix(action, speed) ?: return
        moveJob?.cancel()
        currentMove = action
        log("ACT  $action  L=$l R=$r  ${dur}ms", K_ACT)
        moveJob = scope.launch {
            val end = SystemClock.elapsedRealtime() + dur
            while (isActive && SystemClock.elapsedRealtime() < end) {
                BtLink.send("M,$l,$r")
                delay(200)
            }
            BtLink.send("S")
            currentMove = "stopped"
        }
    }

    private fun stopMove() {
        moveJob?.cancel()
        moveJob = null
        BtLink.send("S")
        currentMove = "stopped"
    }

    // ================= camera =============================================

    private fun startCamera(owner: LifecycleOwner) {
        val future = ProcessCameraProvider.getInstance(app)
        future.addListener({
            try {
                val provider = future.get()
                cameraProvider = provider
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                analysis.setAnalyzer(analysisExecutor) { proxy ->
                    try {
                        if (wantFrame) {
                            wantFrame = false
                            var bmp = proxy.toBitmap()
                            val rot = proxy.imageInfo.rotationDegrees
                            if (rot != 0) {
                                val m = Matrix().apply { postRotate(rot.toFloat()) }
                                bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
                            }
                            val scale = 640f / max(bmp.width, bmp.height)
                            if (scale < 1f) {
                                bmp = Bitmap.createScaledBitmap(
                                    bmp, (bmp.width * scale).toInt(), (bmp.height * scale).toInt(), true,
                                )
                            }
                            val bos = ByteArrayOutputStream()
                            bmp.compress(Bitmap.CompressFormat.JPEG, 60, bos)
                            frameB64 = Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP)
                            frameSeq++
                        }
                    } catch (_: Exception) {
                    } finally {
                        proxy.close()
                    }
                }
                provider.unbindAll()
                provider.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, analysis)
                log("Camera: online")
            } catch (e: Exception) {
                cameraProvider = null
                log("Camera error: ${e.message}", K_ERR)
            }
        }, ContextCompat.getMainExecutor(app))
    }

    private suspend fun captureFrame(): String? {
        if (cameraProvider == null) return null
        val before = frameSeq
        wantFrame = true
        repeat(50) {
            if (frameSeq != before) return frameB64
            delay(30)
        }
        wantFrame = false
        return null
    }

    // ================= speech out =========================================

    private fun initTts() {
        tts = TextToSpeech(app) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = true
                applyLang(Store.voiceLang, true)
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) {
                        scope.launch { speakingDone() }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        scope.launch { speakingDone() }
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        scope.launch { speakingDone() }
                    }
                })
            } else {
                log("Text-to-speech unavailable on this phone", K_ERR)
            }
        }
    }

    private fun applyLang(tag: String, warn: Boolean) {
        val code = tts?.setLanguage(Locale.forLanguageTag(tag.ifBlank { Store.voiceLang }))
        if (warn && (code == TextToSpeech.LANG_MISSING_DATA || code == TextToSpeech.LANG_NOT_SUPPORTED)) {
            log("Voice language $tag not installed; using default voice", K_ERR)
        }
    }

    private fun speak(text: String, lang: String) {
        if (!ttsReady || text.isBlank()) return
        applyLang(lang, false)
        speaking = true
        eyes.speaking = true
        speakDeadline = SystemClock.elapsedRealtime() + 4000L + text.length * 90L
        runCatching { recognizer?.cancel() }
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "u${nextId++}")
    }

    private fun speakingDone() {
        if (!speaking) return
        speaking = false
        eyes.speaking = false
        scheduleListen(300)
    }

    // ================= speech in ==========================================

    private fun scheduleListen(ms: Long) {
        listenJob?.cancel()
        listenJob = scope.launch {
            delay(ms)
            startListening()
        }
    }

    private fun startListening() {
        if (!active || speaking) return
        if (!SpeechRecognizer.isRecognitionAvailable(app)) {
            log("Speech recognition not available. Install or enable the Google app.", K_ERR)
            return
        }
        if (recognizer == null) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(app).apply { setRecognitionListener(listener) }
        }
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Store.voiceLang)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, app.packageName)
        }
        try {
            recognizer?.startListening(i)
        } catch (e: Exception) {
            log("Mic error: ${e.message}", K_ERR)
            runCatching { recognizer?.destroy() }
            recognizer = null
            scheduleListen(1500)
        }
    }

    private fun onHeard(text: String) {
        log("HEARD  \"$text\"", K_IN)
        if (currentMove != "stopped") {
            stopMove()
            log("ACT  stop (heard you)", K_ACT)
        }
        enqueue(Ev.Heard(text))
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {
            eyes.listening = true
        }

        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {
            eyes.listening = false
        }

        override fun onError(error: Int) {
            eyes.listening = false
            liveHeard = ""
            when (error) {
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                    log("Microphone permission is missing", K_ERR)
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_CLIENT -> {
                    runCatching { recognizer?.destroy() }
                    recognizer = null
                    scheduleListen(900)
                }
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> scheduleListen(150)
                else -> scheduleListen(800)
            }
        }

        override fun onResults(results: Bundle?) {
            eyes.listening = false
            liveHeard = ""
            val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()?.trim().orEmpty()
            if (text.isNotBlank()) onHeard(text)
            scheduleListen(200)
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val t = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()?.trim().orEmpty()
            if (t.isNotBlank()) liveHeard = t
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    // ================= on-screen answer ===================================

    private fun showText(t: String) {
        textJob?.cancel()
        textJob = scope.launch {
            eyes.fadeOut()
            delay(450)
            displayText = t
            delay((t.length * 70L + 2500L).coerceIn(4000L, 20_000L))
            var guard = 0
            while (speaking && guard < 100) {
                delay(100)
                guard++
            }
            displayText = null
            delay(450)
            eyes.fadeIn()
        }
    }
}
