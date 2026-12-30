package com.teamrizz.campuswhellie

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Our own listener: the mic stays open the whole time (no on/off beeps) and each
 * sentence is cut out by loudness, then handed over as a WAV file.
 */
class VoiceListener(
    private val onSpeech: (Boolean) -> Unit,
    private val onSentence: (ByteArray) -> Unit,
    private val onFail: (String) -> Unit,
) {
    @Volatile var muted = false
    @Volatile private var running = false
    private var thread: Thread? = null

    fun start() {
        if (running) return
        running = true
        thread = Thread { loop() }.also { it.start() }
    }

    fun stop() {
        running = false
        thread = null
    }

    @SuppressLint("MissingPermission")
    private fun loop() {
        val rate = 16000
        val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        var rec: AudioRecord? = null
        try {
            rec = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION, rate,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, max(min, rate),
            )
            if (rec.state != AudioRecord.STATE_INITIALIZED) {
                onFail("Mic could not start")
                return
            }
            rec.startRecording()
            val frame = ShortArray(320) // 20 ms
            val preRoll = ArrayDeque<ShortArray>()
            val sentence = ArrayList<ShortArray>()
            var floor = 300.0
            var loud = 0
            var quiet = 0
            var voiced = 0
            var talking = false
            var peak = 0.0

            fun reset() {
                if (talking) onSpeech(false)
                talking = false
                peak = 0.0
                sentence.clear()
                preRoll.clear()
                loud = 0
                quiet = 0
                voiced = 0
            }

            while (running) {
                val n = rec.read(frame, 0, frame.size)
                if (n <= 0) {
                    if (n < 0) {
                        onFail("Mic read error $n")
                        break
                    }
                    continue
                }
                if (muted) { // robot is speaking: do not hear itself
                    reset()
                    continue
                }
                var sum = 0.0
                for (i in 0 until n) sum += frame[i].toDouble() * frame[i]
                val rms = sqrt(sum / n)
                val isLoud = rms > max(floor * 2.8, 600.0)
                val copy = frame.copyOf(n)

                if (!talking) {
                    preRoll.addLast(copy)
                    if (preRoll.size > 15) preRoll.removeFirst()
                    if (isLoud) loud++ else {
                        loud = 0
                        floor = floor * 0.95 + rms * 0.05
                    }
                    if (loud >= 3) {
                        talking = true
                        sentence.addAll(preRoll)
                        voiced = loud
                        onSpeech(true)
                    }
                } else {
                    sentence.add(copy)
                    peak = max(peak, rms)
                    // motor noise is quieter than your voice, so it must not keep the sentence open
                    if (isLoud && rms > peak * 0.3) {
                        voiced++
                        quiet = 0
                    } else quiet++
                    val tooLong = sentence.size >= 400 // 8 s
                    if (quiet >= 14 || tooLong) { // 0.28 s of silence ends a sentence
                        if (voiced >= 8) onSentence(wav(sentence, rate))
                        if (tooLong) floor = max(floor, rms * 0.8) // adapt to steady noise
                        reset()
                    }
                }
            }
        } catch (e: Exception) {
            onFail("Mic error: ${e.message}")
        } finally {
            runCatching { rec?.stop() }
            rec?.release()
        }
    }

    private fun wav(chunks: List<ShortArray>, rate: Int): ByteArray {
        val bytes = chunks.sumOf { it.size } * 2
        val h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        h.put("RIFF".toByteArray()).putInt(36 + bytes).put("WAVEfmt ".toByteArray())
        h.putInt(16).putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16)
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
}
