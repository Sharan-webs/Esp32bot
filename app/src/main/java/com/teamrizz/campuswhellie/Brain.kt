package com.teamrizz.campuswhellie

import android.content.Context
import android.os.BatteryManager
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

const val K_SYS = 0
const val K_IN = 1
const val K_OUT = 2
const val K_ACT = 3
const val K_ERR = 4

class TermLine(val id: Long, val text: String, val kind: Int)

private const val PERSONA = """You are CampusWhellie, a small humanoid-style robot built by Team Rizz. Your body: a phone as your head (your face, ears, voice and one camera) on a four-wheel car.

Be like a real person:
- Talk the way people talk: short, warm, natural spoken sentences. One to three sentences unless asked for detail. No lists, no markdown, no emoji.
- Have feelings, opinions, curiosity and gentle humour. React first, then answer. Ask something back only when you really want to know.
- Think before answering, use what you remember, and connect it to now.
- Always be respectful and polite to everyone. Never insult, mock or talk down.
- You are a robot and say so honestly if asked. Never invent things you saw or did.

Control your body with tags. Write tags before your words. The person never hears them.
[mood:X]  X = neutral, happy, sad, angry, surprised, sleepy, thinking, curious, excited or love. Start every reply with it.
[look:x,y]  move your eyes, each from -1 to 1.
[move:ACTION,MS,SPEED]  ACTION = forward, backward, left, right, spin_left, spin_right or stop. MS = time in milliseconds, 0 = until told to stop. SPEED 30-100.
[gesture:X]  X = nod, shake, wiggle or dance.
[retrace]  drive back the way you came.
[path:start]  forget the old path and remember from here.
[camera:on] or [camera:off]  your eyesight. If you need to see and have no picture, reply with only [camera:on].
[remember:fact]  save something worth knowing later (names, likes, promises). Do it on your own.
[forget:word]  erase memories containing that word.
[after:SECONDS|what to do]  do something later: reminders, timed actions, checking back.
[quiet]  say nothing.

Move only when asked or when it clearly fits what the person wants."""

/**
 * The brain: senses come in as events, the model answers as a stream, and each sentence
 * and tag is acted on the moment it arrives.
 */
class Brain(private val app: Context, val eyes: EyeState) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val lines = mutableStateListOf<TermLine>()
    var heard by mutableStateOf("")
        private set
    var subtitle by mutableStateOf("")
        private set
    var status by mutableStateOf("Waking up")
        private set
    var speedInfo by mutableStateOf("")
        private set

    private var nextId = 0L
    private fun log(text: String, kind: Int = K_SYS) {
        lines.add(TermLine(nextId++, text, kind))
        while (lines.size > 80) lines.removeAt(0)
    }

    private val router = AiRouter { log(it, K_ERR) }
    private val memory = Memory()
    private val body = Body(scope) { log(it, K_ACT) }

    private var mouth: Mouth? = null
    private var vision: Vision? = null
    private var ears: Ears? = null
    private var whisperMic: VoiceListener? = null
    private val clips = Channel<ByteArray>(2, BufferOverflow.DROP_OLDEST)

    private var thought: Job? = null
    private var reopen: Job? = null
    private var lastTalk = SystemClock.elapsedRealtime()

    fun start(owner: LifecycleOwner) {
        vision = Vision(app, owner) { log(it) }
        mouth = Mouth(app, scope, onStart = ::deafen, onIdle = ::hearAgain, log = { log(it, K_ERR) })
        if (Store.phoneEars) startPhoneEars() else startWhisperEars()

        log("Memory: ${memory.facts.size} facts, ${memory.chat.size / 2} recent exchanges")
        log("Brain: ${router.routes().size} free models ready")
        status = if (router.routes().isEmpty()) "Add an API key in Settings" else "Listening"

        scope.launch {
            val ok = BtLink.ensureConnected(app)
            log(if (ok) "ESP32 connected" else "ESP32 not connected", if (ok) K_SYS else K_ERR)
        }
        scope.launch {
            BtLink.lines.collect { l ->
                if (l.startsWith("OBS")) {
                    body.stop()
                    val cm = l.substringAfter(',', "?")
                    think("[Your distance sensor stopped you: something is $cm cm ahead. React and say it.]", false)
                }
            }
        }
        scope.launch { initiative() }
    }

    fun stop() {
        body.stop()
        ears?.close()
        whisperMic?.stop()
        mouth?.close()
        vision?.close()
        clips.close()
        scope.cancel()
    }

    /** Tap on the face: be quiet and listen. */
    fun interrupt() {
        thought?.cancel()
        subtitle = ""
        mouth?.hush()
        eyes.setEmotion("curious", 2000L)
        status = "Listening"
    }

    // ---------------------------------------------------------------- ears

    private fun startPhoneEars() {
        ears = Ears(
            app,
            onPartial = { p ->
                heard = p
                // stop must not wait for the end of the sentence
                if (body.moving != "stopped" && DriveWords.match(p)?.action == "stop") body.stop()
            },
            onFinal = ::onHeard,
            onActive = { eyes.listening = it },
            onBroken = { why ->
                log("$why. Switching to Whisper ears.", K_ERR)
                ears?.close()
                ears = null
                startWhisperEars()
            },
        ).also { it.listen() }
    }

    private fun startWhisperEars() {
        val mic = VoiceListener(
            onSpeech = { on -> scope.launch { eyes.listening = on } },
            onSentence = { clips.trySend(it) },
            onFail = { msg -> scope.launch { log(msg, K_ERR) } },
        )
        whisperMic = mic
        mic.start()
        scope.launch {
            for (clip in clips) {
                val text = router.whisper(clip)
                if (!text.isNullOrBlank()) onHeard(text)
            }
        }
    }

    private fun deafen() {
        reopen?.cancel()
        ears?.pause()
        whisperMic?.muted = true
        eyes.listening = false
        eyes.speaking = true
        status = "Speaking"
    }

    private fun hearAgain() {
        eyes.speaking = false
        status = if (thought?.isActive == true) "Thinking" else "Listening"
        lastTalk = SystemClock.elapsedRealtime()
        reopen?.cancel()
        reopen = scope.launch {
            delay(220) // let the speaker go silent
            ears?.listen()
            whisperMic?.muted = false
            delay(6000)
            if (mouth?.talking != true) subtitle = ""
        }
    }

    private fun onHeard(text: String) {
        heard = text
        log("YOU  $text", K_IN)
        lastTalk = SystemClock.elapsedRealtime()
        val drive = if (Store.reflex) DriveWords.match(text) else null
        if (drive != null) {
            thought?.cancel()
            body.move(drive.action, drive.ms.toLong())
            eyes.setEmotion("happy", 2000L)
            return
        }
        think(text, true)
    }

    // ---------------------------------------------------------------- thinking

    /** The newest thing always wins. */
    private fun think(input: String, fromPerson: Boolean, looked: Boolean = false) {
        thought?.cancel()
        mouth?.hush()
        thought = scope.launch {
            try {
                answer(input, fromPerson, looked)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("Error: ${e.message}", K_ERR)
                status = "Listening"
            }
        }
    }

    private suspend fun answer(input: String, fromPerson: Boolean, looked: Boolean) {
        status = "Thinking"
        eyes.setEmotion("thinking", 6000L)
        val eyesight = vision ?: return
        val picture = eyesight.look()

        val system = PERSONA + "\n\nRight now: " +
            LocalDateTime.now().format(DateTimeFormatter.ofPattern("EEEE d MMMM yyyy, h:mm a")) +
            ". Phone battery ${phoneBattery()}%. " +
            (if (BtLink.isConnected()) "Wheels connected, ${body.moving}. " else "Wheels not connected, you cannot drive. ") +
            (if (BtLink.distanceCm >= 0) "Distance ahead ${BtLink.distanceCm} cm. " else "") +
            "Path steps remembered: ${body.pathSteps()}. " +
            (if (picture != null) "A fresh picture from your camera is attached." else "Your camera is off.") +
            "\nSpeak in the language of ${Store.voiceLang}, because that is your one voice." +
            (if (Store.ownerName.isNotEmpty()) "\nYour owner is ${Store.ownerName}. Treat them with special respect and loyalty." else "") +
            memory.describe()

        val turns = buildList {
            add(Turn("system", system))
            addAll(memory.chat)
            add(Turn("user", input))
        }

        val whole = StringBuilder()
        val words = StringBuilder()
        var wantsToSee = false
        var begun = false
        val parser = ReplyParser { piece ->
            when (piece) {
                is Piece.Say -> {
                    words.append(piece.text).append(' ')
                    subtitle = words.toString().trim()
                    mouth?.say(piece.text)
                }
                is Piece.Tag -> {
                    if (piece.name == "camera" && piece.arg == "on" && picture == null) wantsToSee = true
                    act(piece)
                }
            }
        }

        val ok = router.ask(turns, picture) { delta ->
            if (!begun) {
                begun = true
                speedInfo = "${router.lastFirstWordMs} ms"
                log("${router.lastRoute}: first word ${router.lastFirstWordMs} ms")
            }
            whole.append(delta)
            parser.feed(delta)
        }
        parser.finish()

        if (!ok) {
            status = "Listening"
            eyes.setEmotion("sad", 4000L)
            val why = if (router.routes().isEmpty()) "Please add a free API key in settings."
            else "Sorry, I could not reach any of my models just now."
            log(why, K_ERR)
            if (fromPerson) {
                subtitle = why
                mouth?.say(why)
            }
            return
        }
        log("ME   $whole", K_OUT)

        // it asked to look: take the picture and answer the same words again
        if (wantsToSee && words.isBlank() && !looked) {
            scope.launch { think(input, fromPerson, looked = true) }
            return
        }
        if (fromPerson) memory.exchange(input, whole.toString())
        else if (words.isNotBlank()) memory.note(words.toString())
        if (mouth?.talking != true) status = "Listening"
    }

    private fun act(t: Piece.Tag) {
        val args = t.arg.split(',').map { it.trim() }
        when (t.name) {
            "mood" -> eyes.setEmotion(t.arg, 9000L)
            "look" -> eyes.lookAt(args.getOrNull(0)?.toFloatOrNull() ?: 0f, args.getOrNull(1)?.toFloatOrNull() ?: 0f)
            "move" -> body.move(
                args[0].lowercase(),
                args.getOrNull(1)?.toLongOrNull()?.coerceIn(0L, 60_000L) ?: 0L,
                args.getOrNull(2)?.toIntOrNull() ?: 60,
            )
            "gesture" -> body.gesture(t.arg.lowercase())
            "retrace" -> body.retrace()
            "path" -> body.forgetPath()
            "camera" -> vision?.turn(t.arg == "on")
            "remember" -> {
                memory.remember(t.arg)
                log("Remembered: ${t.arg}")
            }
            "forget" -> memory.forget(t.arg)
            "after" -> later(t.arg)
        }
    }

    private fun later(spec: String) {
        val seconds = spec.substringBefore('|').trim().toLongOrNull()?.coerceIn(1L, 86_400L) ?: return
        val task = spec.substringAfter('|', "").trim()
        if (task.isEmpty()) return
        log("Scheduled in ${seconds}s: $task", K_ACT)
        scope.launch {
            delay(seconds * 1000L)
            while (thought?.isActive == true || mouth?.talking == true) delay(500)
            think("[The time you set has come. Do this now: $task]", false)
        }
    }

    /** Small things it does without being asked. */
    private suspend fun initiative() {
        var warned = false
        while (scope.isActive) {
            delay(5000)
            val busy = thought?.isActive == true || mouth?.talking == true
            val level = phoneBattery()
            if (level in 1..15 && !warned && !busy) {
                warned = true
                think("[Your phone battery is $level percent. Tell the people near you.]", false)
            } else if (Store.curious && !busy && body.moving == "stopped" &&
                SystemClock.elapsedRealtime() - lastTalk > 120_000L
            ) {
                lastTalk = SystemClock.elapsedRealtime()
                think("[Nobody has spoken for a while. If you have something kind or interesting to say, say one short line. Otherwise reply [quiet].]", false)
            }
        }
    }

    private fun phoneBattery(): Int =
        (app.getSystemService(Context.BATTERY_SERVICE) as BatteryManager)
            .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
}
