package com.teamrizz.campuswhellie

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * The robot's own ears. The microphone is opened once and stays open, so there are no beeps.
 * An offline neural model (Vosk) inside the app turns sound into words while you speak.
 * For languages it does not know, a sentence is cut out by loudness and sent to Whisper.
 * All callbacks arrive on the listening thread.
 */
class Ears(
    private val app: Context,
    private val onPartial: (String) -> Unit,
    private val onSentence: (draft: String, wav: ByteArray) -> Unit,
    private val onLevel: (Float) -> Unit,
    private val onLog: (String) -> Unit,
) {
    /** True while the robot is speaking, so it does not hear itself. */
    @Volatile var deaf = false
    @Volatile private var running = false

    fun start() {
        if (running) return
        running = true
        Thread({ run() }, "ears").start()
    }

    fun stop() {
        running = false
    }

    private fun run() {
        var rec: AudioRecord? = null
        var vosk: Recognizer? = null
        var noise: NoiseSuppressor? = null
        var gain: AutomaticGainControl? = null
        try {
            vosk = loadVosk()
            rec = openMic() ?: return onLog("Microphone could not start. Check the permission.")
            if (NoiseSuppressor.isAvailable()) {
                noise = NoiseSuppressor.create(rec.audioSessionId)?.also { it.setEnabled(true) }
            }
            if (AutomaticGainControl.isAvailable()) {
                gain = AutomaticGainControl.create(rec.audioSessionId)?.also { it.setEnabled(true) }
            }
            rec.startRecording()
            onLog(if (vosk != null) "Own ears ready (offline)" else "Own ears ready (Whisper)")
            listen(rec, vosk)
        } catch (e: Throwable) { // a missing native library is an Error, not an Exception
            onLog("Ears failed: ${e.message}")
        } finally {
            runCatching { rec?.stop() }
            rec?.release()
            noise?.release()
            gain?.release()
            vosk?.close()
            running = false
        }
    }

    @SuppressLint("MissingPermission")
    private fun openMic(): AudioRecord? {
        val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        for (source in intArrayOf(MediaRecorder.AudioSource.VOICE_RECOGNITION, MediaRecorder.AudioSource.MIC)) {
            val r = AudioRecord(
                source, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, max(min * 2, RATE * 2),
            )
            if (r.state == AudioRecord.STATE_INITIALIZED) return r
            r.release()
        }
        return null
    }

    private fun listen(rec: AudioRecord, vosk: Recognizer?) {
        val frame = ShortArray(FRAME)
        val before = ArrayDeque<ShortArray>() // the moment before speech starts
        val speech = ArrayList<ShortArray>()
        var floor = 200.0
        var loud = 0
        var quiet = 0
        var talking = false
        var partial = ""
        var same = 0
        var tick = 0

        fun reset() {
            speech.clear()
            before.clear()
            loud = 0
            quiet = 0
            talking = false
            partial = ""
            same = 0
        }

        fun deliver(draft: String) {
            if (draft !in JUNK && speech.isNotEmpty()) onSentence(draft, wav(speech))
            reset()
        }

        var wasDeaf = false
        while (running) {
            val n = rec.read(frame, 0, FRAME)
            if (n < 0) {
                onLog("Microphone read error $n")
                return
            }
            if (n == 0) continue
            if (deaf) {
                if (!wasDeaf) {
                    vosk?.reset()
                    reset()
                    onLevel(0f)
                }
                wasDeaf = true
                continue
            }
            wasDeaf = false

            var sum = 0.0
            for (i in 0 until n) sum += frame[i].toDouble() * frame[i]
            val rms = sqrt(sum / n)
            if (++tick % 3 == 0) onLevel(min(1f, (rms / 4000.0).toFloat()))
            val isLoud = rms > max(floor * 2.2, 220.0)
            if (!isLoud) floor = floor * 0.97 + rms * 0.03

            val copy = frame.copyOf(n)
            if (talking || partial.isNotEmpty()) speech.add(copy)
            else {
                before.addLast(copy)
                if (before.size > 12) before.removeFirst()
            }

            if (vosk != null) {
                if (vosk.acceptWaveForm(frame, n)) {
                    val text = JSONObject(vosk.result).optString("text").trim()
                    if (text.isNotEmpty()) deliver(text) else reset()
                    continue
                }
                val now = JSONObject(vosk.partialResult).optString("partial").trim()
                if (now.isNotEmpty() && now != partial) {
                    if (speech.isEmpty()) speech.addAll(before)
                    partial = now
                    same = 0
                    onPartial(now)
                } else if (partial.isNotEmpty()) {
                    same++
                    if (isLoud) quiet = 0 else quiet++
                    // about 0.6 s of silence, or words that stopped changing in a noisy room
                    if ((quiet >= 6 && same >= 6) || same >= 18 || speech.size >= MAX_FRAMES) {
                        val text = JSONObject(vosk.finalResult).optString("text").trim()
                        deliver(text.ifEmpty { partial })
                    }
                }
            } else {
                if (!talking) {
                    loud = if (isLoud) loud + 1 else 0
                    if (loud >= 2) {
                        talking = true
                        speech.addAll(before)
                        quiet = 0
                    }
                } else {
                    quiet = if (isLoud) 0 else quiet + 1
                    if (quiet >= 7 || speech.size >= MAX_FRAMES) {
                        if (speech.size - quiet >= 5) deliver("") else reset()
                    }
                }
            }
        }
    }

    /** The bundled model is Indian English. Other languages go to Whisper. */
    private fun loadVosk(): Recognizer? {
        if (!Store.voiceLang.startsWith("en")) return null
        return try {
            val model = shared ?: Model(unpack().absolutePath).also { shared = it }
            Recognizer(model, RATE.toFloat())
        } catch (e: Throwable) {
            onLog("Offline model unavailable: ${e.message}")
            null
        }
    }

    /** Copies the model out of the APK the first time. */
    private fun unpack(): File {
        val target = File(app.filesDir, "ears-en-in")
        val done = File(target, ".done")
        if (done.exists()) return target
        onLog("Preparing ears (first time only)...")
        target.deleteRecursively()
        fun copy(path: String, out: File) {
            val children = app.assets.list(path).orEmpty()
            if (children.isEmpty()) {
                out.parentFile?.mkdirs()
                app.assets.open(path).use { input -> out.outputStream().use { input.copyTo(it) } }
            } else {
                children.forEach { copy("$path/$it", File(out, it)) }
            }
        }
        copy("model", target)
        done.createNewFile()
        return target
    }

    private fun wav(chunks: List<ShortArray>): ByteArray {
        val bytes = chunks.sumOf { it.size } * 2
        val h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        h.put("RIFF".toByteArray()).putInt(36 + bytes).put("WAVEfmt ".toByteArray())
        h.putInt(16).putShort(1).putShort(1).putInt(RATE).putInt(RATE * 2).putShort(2).putShort(16)
        h.put("data".toByteArray()).putInt(bytes)
        val out = ByteArrayOutputStream(44 + bytes)
        out.write(h.array())
        for (c in chunks) {
            val b = ByteBuffer.allocate(c.size * 2).order(ByteOrder.LITTLE_ENDIAN)
            c.forEach { b.putShort(it) }
            out.write(b.array())
        }
        return out.toByteArray()
    }

    private companion object {
        const val RATE = 16000
        const val FRAME = 1600 // 0.1 s
        const val MAX_FRAMES = 150 // 15 s
        val JUNK = setOf("the", "a", "huh", "hm", "uh", "um")
        @Volatile var shared: Model? = null
    }
}
